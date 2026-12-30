package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantEntity;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Canonical comparisons shared by the durable contract and the SQL renderer. */
final class PortableInvariants {
    private PortableInvariants() {}

    static List<Map<String, String>> compile(List<InvariantEntity> rules, Map<String, String> fields) {
        if (rules == null || rules.isEmpty()) return List.of();
        // An invariant is a conjunction. Reordering or repeating a check leaves the contract unchanged.
        var checks = new TreeMap<String, Map<String, String>>();
        int remaining = 64;
        for (var rule : rules) {
            if (rule == null || rule.conditions() == null || rule.conditions().isEmpty()) throw unsupported(rule);
            for (var condition : rule.conditions()) {
                if (condition == null || condition.custom() || condition.expression() == null
                        || condition.expression().length() > 4096) throw unsupported(rule);
                List<String> tokens;
                try {
                    tokens = InvariantExpression.tokens(condition.expression());
                } catch (IllegalArgumentException invalid) {
                    throw unsupported(rule);
                }
                if (tokens.size() % 4 != 3) throw unsupported(rule);
                for (int i = 0; i < tokens.size(); i += 4) {
                    if (--remaining < 0 || (i > 0 && !"and".equalsIgnoreCase(tokens.get(i - 1))
                            && !"&&".equals(tokens.get(i - 1)))) throw unsupported(rule);
                    var left = tokens.get(i);
                    if (!integerField(left, fields)) throw unsupported(rule);
                    var op = switch (tokens.get(i + 1)) {
                        case "=", "==" -> "=";
                        case "!=", "<>" -> "<>";
                        case ">" -> ">";
                        case ">=" -> ">=";
                        case "<" -> "<";
                        case "<=" -> "<=";
                        default -> throw unsupported(rule);
                    };
                    var right = tokens.get(i + 2);
                    var check = new TreeMap<String, String>();
                    check.put("left", left);
                    check.put("operator", op);
                    if (integerField(right, fields)) {
                        check.put("rightField", right);
                    } else {
                        if (!right.matches("-?(0|[1-9][0-9]{0,9})")) throw unsupported(rule);
                        try {
                            right = Integer.toString(Integer.parseInt(right));
                        } catch (NumberFormatException outOfRange) {
                            throw unsupported(rule);
                        }
                        check.put("integerValue", right);
                    }
                    checks.put(left + " " + op + " " + right, check);
                }
                if (InvariantExpression.toJava(condition.expression(), fields).isEmpty()) throw unsupported(rule);
            }
        }
        return List.copyOf(checks.values());
    }

    private static boolean integerField(String name, Map<String, String> fields) {
        return name.matches("[a-z][a-zA-Z0-9]*") && "integer".equals(fields.get(name));
    }

    private static IllegalArgumentException unsupported(InvariantEntity rule) {
        return new IllegalArgumentException("Portable service: unsupported aggregate invariant "
                + (rule == null ? "" : rule.id())
                + ". Use up to 64 comparisons of required integer fields to fields or int32 literals, joined by AND.");
    }
}
