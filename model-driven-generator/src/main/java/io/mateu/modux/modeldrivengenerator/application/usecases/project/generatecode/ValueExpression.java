package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What a modeled step puts in a field, when it is written in a small language of values: a literal,
 * a field, what the operation receives, today, and sums of those.
 *
 * <pre>
 *   CONFIRMED                    stock - input.quantity
 *   (price + extra) * units      today + 30
 *   'ref-' + number              total &gt; 100
 *   departure - arrival          (the days between them)
 * </pre>
 *
 * With an operand that is empty the result is empty. A division is not translated (how it rounds is a
 * decision), nor is anything else: the step stays as a hook for the developer.
 */
public final class ValueExpression {

    private ValueExpression() {
    }

    private record Term(String code, String type, boolean literal) {}

    /**
     * {@code operands}: what can be named → {@code "type|java"}, as {@link InvariantExpression} takes
     * its derived operands; {@code type}: what the field holds (an enumeration: {@code enum:Class:A,B}).
     */
    public static Optional<String> toJava(String expression, String type, Map<String, String> operands, String todayCode) {
        if (expression == null || expression.isBlank() || type == null) return Optional.empty();
        var text = expression.trim();
        try {
            if (type.equals("bool")) {
                if (text.equalsIgnoreCase("true") || text.equalsIgnoreCase("false")) return Optional.of(text.toLowerCase(Locale.ROOT));
                // copied as it is: what nobody said stays unsaid, it does not become a no
                var copied = operands.get(text.trim());
                if (copied != null && copied.startsWith("bool|")) return Optional.of(copied.substring("bool|".length()));
                return InvariantExpression.decisionToJava(text, operands, todayCode);
            }
            if (type.startsWith("enum:") && !operands.containsKey(text)) {
                return Optional.of(InvariantExpression.enumConstant(type, unquoted(text)));
            }
            var parser = new Parser(tokens(text), type, operands, todayCode);
            var term = parser.sum();
            if (parser.pos != parser.tokens.size()) return Optional.empty();
            var code = parser.as(term, type);
            // on its own an empty value is just that; in a sum it would fail
            var guards = parser.combined ? parser.nullable : Set.<String>of();
            return Optional.of(guards.isEmpty() ? code
                    : guards.stream().map(g -> g + " == null").collect(Collectors.joining(" || ")) + " ? null : " + code);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String unquoted(String s) {
        return s.length() > 1 && (s.charAt(0) == '\'' || s.charAt(0) == '"') && s.charAt(s.length() - 1) == s.charAt(0) ? s.substring(1, s.length() - 1) : s;
    }

    private static List<String> tokens(String s) {
        var out = new ArrayList<String>();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }
            if (c == '\'' || c == '"') {
                int j = s.indexOf(c, i + 1);
                if (j < 0) throw new IllegalArgumentException("unclosed text");
                out.add("'" + s.substring(i + 1, j));
                i = j + 1;
                continue;
            }
            if ("()+-*".indexOf(c) >= 0) { out.add(String.valueOf(c)); i++; continue; }
            int j = i;
            while (j < s.length() && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_' || s.charAt(j) == '.')) j++;
            if (j == i) throw new IllegalArgumentException("unexpected " + c);
            out.add(s.substring(i, j));
            i = j;
        }
        return out;
    }

    private static final class Parser {
        final List<String> tokens;
        final String target;
        final Map<String, String> operands;
        final String todayCode;
        final Set<String> nullable = new LinkedHashSet<>();
        boolean combined;
        int pos;

        Parser(List<String> tokens, String target, Map<String, String> operands, String todayCode) {
            this.tokens = tokens;
            this.target = target;
            this.operands = operands;
            this.todayCode = todayCode;
        }

        boolean accept(String t) {
            if (pos < tokens.size() && tokens.get(pos).equals(t)) { pos++; return true; }
            return false;
        }

        Term sum() {
            var left = product();
            while (true) {
                var op = accept("+") ? "+" : accept("-") ? "-" : null;
                if (op == null) return left;
                left = combine(left, op, product());
            }
        }

        Term product() {
            var left = operand();
            while (accept("*")) left = combine(left, "*", operand());
            return left;
        }

        Term operand() {
            if (pos >= tokens.size()) throw new IllegalArgumentException("missing operand");
            var t = tokens.get(pos++);
            if (t.equals("(")) {
                var inner = sum();
                if (!accept(")")) throw new IllegalArgumentException("missing )");
                return new Term("(" + inner.code() + ")", inner.type(), false);
            }
            if (t.equals("-") && pos < tokens.size() && tokens.get(pos).matches("\\d+(\\.\\d+)?")) return number("-" + tokens.get(pos++));
            if (t.startsWith("'")) return new Term("\"" + t.substring(1).replace("\\", "\\\\").replace("\"", "\\\"") + "\"", "string", true);
            if (t.matches("\\d+(\\.\\d+)?")) return number(t);
            var declared = operands.get(t);
            if (declared == null) {
                if (t.equalsIgnoreCase("today") || t.equalsIgnoreCase("businessDate")) return new Term(todayCode, "date", false);
                throw new IllegalArgumentException("unknown " + t);
            }
            int bar = declared.indexOf('|');
            if (bar < 0) throw new IllegalArgumentException("no way to read " + t);
            nullable.add(declared.substring(bar + 1));
            return new Term(declared.substring(bar + 1), declared.substring(0, bar), false);
        }

        Term number(String raw) {
            return new Term(raw, raw.contains(".") ? "decimal" : "integer", true);
        }

        Term combine(Term a, String op, Term b) {
            combined = true;
            if (op.equals("+") && a.type().equals("string") && b.type().equals("string")) return new Term(a.code() + " + " + b.code(), "string", false);
            // the days from one date to another, and a date and a number of days
            if (op.equals("-") && a.type().equals("date") && b.type().equals("date"))
                return new Term("(int) java.time.temporal.ChronoUnit.DAYS.between(" + b.code() + ", " + a.code() + ")", "integer", false);
            if (!op.equals("*") && a.type().equals("date") && b.type().equals("integer"))
                return new Term(a.code() + (op.equals("+") ? ".plusDays(" : ".minusDays(") + b.code() + ")", "date", false);
            if (a.type().equals("integer") && b.type().equals("integer") && !target.equals("decimal"))
                return new Term(a.code() + " " + op + " " + b.code(), "integer", false);
            var method = switch (op) { case "+" -> ".add("; case "-" -> ".subtract("; default -> ".multiply("; };
            return new Term(as(a, "decimal") + method + as(b, "decimal") + ")", "decimal", false);
        }

        String as(Term t, String type) {
            if (type.equals("decimal") && t.literal() && !t.type().equals("string")) return InvariantExpression.decimal(t.code());
            if (type.equals("decimal") && t.type().equals("integer")) {
                combined = true;
                return "java.math.BigDecimal.valueOf(" + t.code() + ")";
            }
            // an enumeration received as text
            if (type.startsWith("enum:") && t.type().equals("string") && !t.literal()) {
                combined = true;
                return InvariantExpression.enumClass(type) + ".valueOf(" + t.code() + ")";
            }
            if (type.matches("date|datetime|time") && t.literal() && t.type().equals("string")) return InvariantExpression.dateLiteral(type, unquoted(t.code()));
            if (!t.type().equals(type)) throw new IllegalArgumentException("a " + t.type() + " in a " + type);
            return t.code();
        }
    }
}
