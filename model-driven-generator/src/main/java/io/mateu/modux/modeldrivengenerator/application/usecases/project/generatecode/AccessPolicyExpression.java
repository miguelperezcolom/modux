package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * An access policy's expression, translated to the Java predicate that the generated
 * {@code {Aggregate}AccessPolicy} evaluates on every row it reads or writes.
 *
 * <pre>
 *   subject.propertyId == resource.propertyId
 *   resource.status != 'DRAFT' or subject.hasRole('MANAGER')
 *   resource.ownerUser == subject.username and not (resource.locked == true)
 *   resource.regionCode in subject.regions
 * </pre>
 *
 * <ul>
 *   <li>{@code resource.<field>}: a field of the aggregate's row.</li>
 *   <li>{@code subject.<name>}: what the caller is. {@code username} and {@code roles}; the
 *       project's scope field (the scopes the caller works in: the one selected, else every one
 *       granted; everything for the system identity); any other name is a claim of the caller's
 *       token, which may hold several values.</li>
 *   <li>A comparison with a {@code subject} side holds when ANY of its values matches:
 *       {@code subject.propertyId == resource.propertyId} lets a user granted three properties see
 *       the rows of the three.</li>
 *   <li>{@code subject.hasRole('X')}, {@code resource.f is empty}, {@code is not empty}, {@code in},
 *       {@code and}, {@code or}, {@code not}, parentheses, 'text', numbers, true/false.</li>
 * </ul>
 *
 * Anything else is not translated ({@link Optional#empty()}): the generator then denies every row
 * and says so, since a policy that silently let everything through would be worse than none.
 */
public final class AccessPolicyExpression {

    private AccessPolicyExpression() {}

    /**
     * @param resourceGetters field name → the Java expression reading it from the row {@code e}
     *     ({@code e.getPropertyId()})
     */
    public static Optional<String> toJava(String expression, Map<String, String> resourceGetters) {
        if (expression == null || expression.isBlank()) return Optional.empty();
        try {
            var parser = new Parser(tokens(expression), resourceGetters);
            var code = parser.or();
            if (parser.pos != parser.tokens.size()) return Optional.empty();
            return Optional.of(code);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** subject → a {@code Values}; resource/literal → an Object. */
    private record Operand(String code, boolean subject) {}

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
            if ("(),".indexOf(c) >= 0) { out.add(String.valueOf(c)); i++; continue; }
            if ("<>=!&|".indexOf(c) >= 0) {
                int j = i + 1;
                while (j < s.length() && "<>=&|".indexOf(s.charAt(j)) >= 0) j++;
                out.add(s.substring(i, j));
                i = j;
                continue;
            }
            int j = i;
            while (j < s.length() && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_' || s.charAt(j) == '.'
                    || (s.charAt(j) == '-' && j == i))) j++;
            if (j == i) throw new IllegalArgumentException("unexpected " + c);
            out.add(s.substring(i, j));
            i = j;
        }
        return out;
    }

    private static final class Parser {
        final List<String> tokens;
        final Map<String, String> getters;
        int pos;

        Parser(List<String> tokens, Map<String, String> getters) {
            this.tokens = tokens;
            this.getters = getters;
        }

        String peek() {
            return pos < tokens.size() ? tokens.get(pos) : null;
        }

        boolean accept(String word) {
            var t = peek();
            if (t != null && t.equalsIgnoreCase(word)) { pos++; return true; }
            return false;
        }

        void expect(String word) {
            if (!accept(word)) throw new IllegalArgumentException("expected " + word);
        }

        String or() {
            var left = and();
            while (accept("or") || accept("||")) left = "(" + left + " || " + and() + ")";
            return left;
        }

        String and() {
            var left = not();
            while (accept("and") || accept("&&")) left = "(" + left + " && " + not() + ")";
            return left;
        }

        String not() {
            if (accept("not") || accept("!")) return "!(" + not() + ")";
            if (accept("(")) {
                var inner = or();
                expect(")");
                return "(" + inner + ")";
            }
            return comparison();
        }

        String comparison() {
            // subject.hasRole('X')
            if ("subject.hasRole".equals(peek())) {
                pos++;
                expect("(");
                var role = peek();
                if (role == null || !role.startsWith("'")) throw new IllegalArgumentException("a role name");
                pos++;
                expect(")");
                return "currentUser.hasRole(" + javaString(role.substring(1)) + ")";
            }
            var left = operand();
            if (accept("is")) {
                var negated = accept("not");
                expect("empty");
                if (left.subject()) return (negated ? "!" : "") + left.code() + ".isEmpty()";
                return (negated ? "!" : "") + "blank(" + left.code() + ")";
            }
            var op = peek();
            if (op == null) {
                // a bare boolean: resource.active / true
                if (left.subject()) throw new IllegalArgumentException("a subject is not a condition");
                return "Boolean.TRUE.equals(" + left.code() + ")";
            }
            String symbol;
            if (accept("==") || accept("=")) symbol = "==";
            else if (accept("!=") || accept("<>")) symbol = "!=";
            else if (accept("in")) symbol = "in";
            else throw new IllegalArgumentException("unknown operator " + op);
            var right = operand();
            if ("in".equals(symbol) && !right.subject()) throw new IllegalArgumentException("in needs a subject list");
            var equal = equality(left, right);
            return "!=".equals(symbol) ? "!" + equal : equal;
        }

        String equality(Operand a, Operand b) {
            if (a.subject() && b.subject()) return a.code() + ".meets(" + b.code() + ")";
            if (a.subject()) return a.code() + ".has(" + b.code() + ")";
            if (b.subject()) return b.code() + ".has(" + a.code() + ")";
            return "same(" + a.code() + ", " + b.code() + ")";
        }

        Operand operand() {
            var t = peek();
            if (t == null) throw new IllegalArgumentException("operand expected");
            pos++;
            if (t.startsWith("'")) return new Operand(javaString(t.substring(1)), false);
            if (t.equalsIgnoreCase("true") || t.equalsIgnoreCase("false")) return new Operand("Boolean." + t.toUpperCase(), false);
            if (t.matches("-?\\d+(\\.\\d+)?")) return new Operand(javaString(t), false);
            if (t.startsWith("resource.")) {
                var field = t.substring("resource.".length());
                var getter = getters.get(field);
                if (getter == null) throw new IllegalArgumentException("unknown field " + field);
                return new Operand(getter, false);
            }
            if (t.startsWith("subject.")) {
                var name = t.substring("subject.".length());
                if (name.isBlank() || name.contains(".")) throw new IllegalArgumentException("bad subject " + name);
                return new Operand("subject(" + javaString(name) + ")", true);
            }
            throw new IllegalArgumentException("unknown operand " + t);
        }

        static String javaString(String s) {
            return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
    }
}
