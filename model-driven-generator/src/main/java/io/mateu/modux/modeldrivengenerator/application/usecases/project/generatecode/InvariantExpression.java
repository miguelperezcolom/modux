package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * An invariant's condition, when it is written in the small language of comparisons, becomes a Java
 * check generated into the aggregate: no AI, no developer hook needed for the obvious rules.
 *
 * <pre>
 *   salida &gt; entrada            adultos &gt;= 1 and adultos &lt;= 4
 *   importe &gt; 0                 estado != 'ANULADA' or motivo is not empty
 *   email is not empty           not (vip and descuento &gt; 50)
 *   isbn != null &amp;&amp; !isbn.isBlank()   (the same, as Java says it)
 * </pre>
 *
 * Operands are the aggregate's plain fields (text, integer, decimal, yes/no, date, date-time, time),
 * one of an enumeration (compared with one of its values, quoted or not: {@code status == CONFIRMED}),
 * literals (numbers, 'text', true/false, dates as 'yyyy-mm-dd') and {@code today}: the business date of
 * the row's scope, not the server's clock ({@code arrival >= today}). An ordering with an empty side
 * holds (whether a field is required is a validation, not an invariant); equality is exact. Anything
 * else — an unknown field, a value object, a function — is not translated: the condition stays for
 * the developer's hook, as before.
 */
public final class InvariantExpression {

    private InvariantExpression() {
    }

    /**
     * {@code fieldTypes}: field name → its primitive type (string, integer, decimal, bool, date, datetime, time).
     * A name may also stand for a derived operand: {@code "type|javaCode"} ({@code state.deductInventory} →
     * {@code "bool|Flow.flag(this.status, \"deductInventory\")"}); a bool one must read as a primitive.
     */
    public static Optional<String> toJava(String expression, Map<String, String> fieldTypes) {
        return toJava(expression, fieldTypes, "java.time.LocalDate.now()");
    }

    /**
     * {@code today} (or {@code businessDate}), when no field has that name, is the date the business is
     * on: {@code todayCode}, the context's {@code BusinessDate.today()} (X-08).
     */
    public static Optional<String> toJava(String expression, Map<String, String> fieldTypes, String todayCode) {
        return toJava(expression, fieldTypes, todayCode, true);
    }

    /**
     * The same language to decide what to do, not to check a rule: here an ordering with an empty
     * side does not hold ({@code total > 1000} without a total is not a big one).
     */
    public static Optional<String> decisionToJava(String expression, Map<String, String> fieldTypes, String todayCode) {
        return toJava(expression, fieldTypes, todayCode, false);
    }

    private static Optional<String> toJava(String expression, Map<String, String> fieldTypes, String todayCode, boolean emptyHolds) {
        if (expression == null || expression.isBlank()) return Optional.empty();
        try {
            var parser = new Parser(tokens(expression), fieldTypes);
            parser.emptyHolds = emptyHolds;
            parser.todayCode = todayCode;
            var java = parser.bool(parser.or());
            if (parser.pos != parser.tokens.size() || !"bool".equals(java.type())) return Optional.empty();
            return Optional.of(java.code());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** The type of an enumeration: its class and its constants. */
    static String enumType(String javaClass, List<String> constants) {
        return "enum:" + javaClass + ":" + String.join(",", constants);
    }

    static String enumClass(String type) {
        return type.split(":", -1)[1];
    }

    /** The constant of an enumeration, or an error: a value it does not have is not a comparison. */
    static String enumConstant(String type, String value) {
        if (!List.of(type.split(":", -1)[2].split(",")).contains(value)) throw new IllegalArgumentException("not a value: " + value);
        return enumClass(type) + "." + value;
    }

    static String dateLiteral(String type, String raw) {
        var javaType = switch (type) { case "date" -> "LocalDate"; case "time" -> "LocalTime"; default -> "LocalDateTime"; };
        var pattern = switch (type) {
            case "date" -> "\\d{4}-\\d{2}-\\d{2}";
            case "time" -> "\\d{2}:\\d{2}(:\\d{2})?";
            default -> "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2})?";
        };
        if (!raw.matches(pattern)) throw new IllegalArgumentException("bad literal");
        return "java.time." + javaType + ".parse(\"" + raw + "\")";
    }

    private record Term(String code, String type, boolean literal, String raw) {}

    static List<String> tokens(String s) {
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
            if ("()".indexOf(c) >= 0) { out.add(String.valueOf(c)); i++; continue; }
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
        final Map<String, String> fields;
        String todayCode = "java.time.LocalDate.now()";
        boolean emptyHolds = true;
        int pos;

        Parser(List<String> tokens, Map<String, String> fields) {
            this.tokens = tokens;
            this.fields = fields;
        }

        String peek() {
            return pos < tokens.size() ? tokens.get(pos) : null;
        }

        boolean accept(String... options) {
            var t = peek();
            if (t == null) return false;
            for (var o : options) if (o.equalsIgnoreCase(t)) { pos++; return true; }
            return false;
        }

        Term or() {
            var left = and();
            while (accept("or", "||")) left = bool(bool(left).code() + " || " + bool(and()).code());
            return left;
        }

        Term and() {
            var left = not();
            while (accept("and", "&&")) left = bool(bool(left).code() + " && " + bool(not()).code());
            return left;
        }

        Term not() {
            if (accept("not", "!")) return bool("!(" + bool(not()).code() + ")");
            return comparison();
        }

        Term comparison() {
            var left = operand();
            if (accept("is")) {
                boolean negated = accept("not");
                var what = peek();
                pos++;
                if (left.literal()) throw new IllegalArgumentException("is on a literal");
                String test;
                if ("empty".equalsIgnoreCase(what)) test = "(" + left.code() + " == null || " + left.code() + ".toString().isBlank())";
                else if ("null".equalsIgnoreCase(what)) test = "(" + left.code() + " == null)";
                else throw new IllegalArgumentException("is " + what);
                return bool(negated ? "!" + test : test);
            }
            var op = peek();
            if (op != null && List.of("==", "=", "!=", "<>", "<", "<=", ">", ">=").contains(op)) {
                pos++;
                var right = operand();
                return compare(left, op, right);
            }
            return left;
        }

        Term operand() {
            var t = peek();
            if (t == null) throw new IllegalArgumentException("missing operand");
            pos++;
            if (t.equals("(")) {
                var inner = or();
                if (!accept(")")) throw new IllegalArgumentException("missing )");
                return new Term("(" + ("bool".equals(inner.type()) ? bool(inner) : inner).code() + ")", inner.type(), false, null);
            }
            if (t.startsWith("'")) return new Term(null, "text", true, t.substring(1));
            if (t.equalsIgnoreCase("null")) return new Term("null", "null", true, t);
            if (t.equalsIgnoreCase("true") || t.equalsIgnoreCase("false")) return new Term(t.toLowerCase(Locale.ROOT), "boolLiteral", true, t);
            if (t.matches("-?\\d+(\\.\\d+)?")) return new Term(null, "number", true, t);
            // a feature switch (X-06): feature('deposits'), declared to the parser as "feature:deposits"
            if (t.equalsIgnoreCase("feature") && "(".equals(peek())) {
                pos++;
                var key = peek();
                if (key == null || !key.startsWith("'")) throw new IllegalArgumentException("feature needs a 'key'");
                pos++;
                if (!accept(")")) throw new IllegalArgumentException("missing )");
                var declared = fields.get("feature:" + key.substring(1));
                int bar = declared == null ? -1 : declared.indexOf('|');
                if (bar < 0) throw new IllegalArgumentException("unknown feature " + key.substring(1));
                return new Term(declared.substring(bar + 1), declared.substring(0, bar), false, null);
            }
            // Java's way of saying «is empty»: isbn.isBlank(), nombre.isEmpty()
            int dot = t.lastIndexOf('.');
            if (dot > 0 && List.of("isBlank", "isEmpty").contains(t.substring(dot + 1)) && accept("(")) {
                var field = t.substring(0, dot);
                var declared = fields.getOrDefault(field, "");
                if (!accept(")") || !"string".equals(declared.split("\\|", 2)[0])) throw new IllegalArgumentException("not a text: " + t);
                var code = declared.contains("|") ? declared.substring(declared.indexOf('|') + 1) : "this." + field;
                return bool("(" + code + " == null || " + code + (t.endsWith("isBlank") ? ".isBlank())" : ".isEmpty())"));
            }
            var type = fields.get(t);
            if (type == null && (t.equalsIgnoreCase("today") || t.equalsIgnoreCase("businessDate"))) {
                return new Term(todayCode, "date", false, null);
            }
            // a bare word is only good as a value of an enumeration
            if (type == null) return new Term(null, "word", true, t);
            // a derived operand («state.deductInventory»): its type and the Java that reads it
            int bar = type.indexOf('|');
            if (bar > 0) return new Term(type.substring(bar + 1), type.substring(0, bar), false, null);
            return new Term("this." + t, type, false, null);
        }

        Term bool(Term t) {
            // a field, or what an operation receives, may be empty: that is not a yes
            if ("bool".equals(t.type()) && t.code() != null && !t.code().matches("this\\.\\w+|\\w+(\\.\\w+\\(\\))+")) return t;
            if ("bool".equals(t.type())) return new Term("Boolean.TRUE.equals(" + t.code() + ")", "bool", false, null);
            throw new IllegalArgumentException("not a condition");
        }

        Term bool(String code) {
            return new Term(code, "bool", false, null);
        }

        Term compare(Term left, String op, Term right) {
            if (left.literal() && right.literal()) throw new IllegalArgumentException("two literals");
            if ("null".equals(left.type()) || "null".equals(right.type())) {
                // x == null / x != null
                var field = "null".equals(left.type()) ? right : left;
                if (field.literal()) throw new IllegalArgumentException("null and a literal");
                if (op.equals("==") || op.equals("=")) return bool("(" + field.code() + " == null)");
                if (op.equals("!=") || op.equals("<>")) return bool("(" + field.code() + " != null)");
                throw new IllegalArgumentException("ordering with null");
            }
            var type = left.literal() ? right.type() : left.type();
            var a = value(left, type);
            var b = value(right, type);
            if (List.of("==", "=", "!=", "<>").contains(op)) {
                var eq = "java.util.Objects.equals(" + a + ", " + b + ")";
                // 100 and 100.00 are the same amount, and not equal to BigDecimal.equals
                if ("decimal".equals(type)) {
                    var both = a + ".compareTo(" + b + ") == 0";
                    eq = left.literal() ? "(" + b + " != null && " + both + ")" : right.literal() ? "(" + a + " != null && " + both + ")"
                            : "(" + a + " == null ? " + b + " == null : " + b + " != null && " + both + ")";
                }
                return bool(op.equals("==") || op.equals("=") ? eq : "!" + eq);
            }
            if (type.equals("bool") || type.startsWith("enum:")) throw new IllegalArgumentException("no order");
            var cmp = switch (op) { case "<" -> "< 0"; case "<=" -> "<= 0"; case ">" -> "> 0"; default -> ">= 0"; };
            // an empty side: the ordering holds (being required is a validation)
            // (today is never empty: no guard, and the calendar is asked once)
            var empty = emptyHolds ? " == null || " : " != null && ";
            var guards = (left.literal() || a.equals(todayCode) ? "" : a + empty)
                    + (right.literal() || b.equals(todayCode) ? "" : b + empty);
            return bool("(" + guards + a + ".compareTo(" + b + ") " + cmp + ")");
        }

        String value(Term t, String type) {
            if (!t.literal()) {
                if (!t.type().equals(type)) throw new IllegalArgumentException("different types");
                return t.code();
            }
            if (type.startsWith("enum:") && List.of("text", "word").contains(t.type())) return enumConstant(type, t.raw());
            return switch (type) {
                case "string" -> {
                    if (!t.type().equals("text")) throw new IllegalArgumentException("text expected");
                    yield TemplateEscapes.javaStringLiteral(t.raw());
                }
                case "integer" -> {
                    if (!t.type().equals("number") || t.raw().contains(".")) throw new IllegalArgumentException("integer expected");
                    yield "Integer.valueOf(" + t.raw() + ")";
                }
                case "decimal" -> {
                    if (!t.type().equals("number")) throw new IllegalArgumentException("number expected");
                    yield decimal(t.raw());
                }
                case "bool" -> {
                    if (!t.type().equals("boolLiteral")) throw new IllegalArgumentException("true/false expected");
                    yield "Boolean." + t.code().toUpperCase(Locale.ROOT);
                }
                case "date", "datetime", "time" -> {
                    if (!t.type().equals("text")) throw new IllegalArgumentException("text expected");
                    yield dateLiteral(type, t.raw());
                }
                default -> throw new IllegalArgumentException("unsupported type " + type);
            };
        }
    }

    /** A number written in a rule, as Java: the ones that have a name go by it. */
    static String decimal(String number) {
        return switch (number) {
            case "0" -> "java.math.BigDecimal.ZERO";
            case "1" -> "java.math.BigDecimal.ONE";
            case "10" -> "java.math.BigDecimal.TEN";
            default -> "new java.math.BigDecimal(\"" + number + "\")";
        };
    }
}
