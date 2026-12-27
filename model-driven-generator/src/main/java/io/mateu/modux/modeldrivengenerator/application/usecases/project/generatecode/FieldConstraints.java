package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldValidationEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A field's validations (X-13) — length, range, pattern, sign, digits, dates in
 * the past or the future — as the two things the generator emits from them: the jakarta annotations
 * Mateu reads to validate the form, and the checks the domain runs on every change (answering 400).
 *
 * <p>{@code params} is short and forgiving: {@code Size} takes {@code max=20}, {@code min=2,max=20},
 * {@code 2..20} or a bare maximum; {@code Min}/{@code Max}/{@code DecimalMin}/{@code DecimalMax} a
 * number; {@code Pattern} the regular expression; {@code Digits} {@code integer=5,fraction=2} or
 * {@code 5,2}.
 */
public final class FieldConstraints {

    private FieldConstraints() {
    }

    /** The jakarta annotations of the field's validations, fully qualified. */
    public static List<String> annotations(ModelFieldEntity field) {
        var out = new ArrayList<String>();
        var required = required(field);
        for (var v : validationsOf(field)) {
            var p = v.params() == null ? "" : v.params().trim();
            var type = String.valueOf(v.type());
            var a = "@jakarta.validation.constraints." + type;
            switch (type) {
                case "Size" -> {
                    var r = size(p);
                    // an optional text may be left empty, and a form sends it as ""
                    if (r != null && !required && r.min() != null && r.min() > 0) {
                        out.add("@jakarta.validation.constraints.Pattern(regexp = \"(?s)(?:.{" + r.min() + ",})?\", message = \"at least " + r.min() + " characters\")");
                        r = new Range(null, r.max());
                    }
                    if (r != null && (r.min() != null || r.max() != null)) out.add(a + "(" + join(r.min() != null ? "min = " + r.min() : null,
                            r.max() != null ? "max = " + r.max() : null) + ")");
                }
                case "Min", "Max" -> number(p).filter(n -> n.matches("-?\\d+")).ifPresent(n -> out.add(a + "(" + n + ")"));
                case "DecimalMin", "DecimalMax" -> number(p).ifPresent(n -> out.add(a + "(\"" + n + "\")"));
                case "Pattern" -> { if (!p.isEmpty() && compiles(p)) out.add(a + "(regexp = \"" + javaString(required ? p : "(?:" + p + ")?") + "\")"); }
                case "Digits" -> {
                    var d = digits(p);
                    if (d != null) out.add(a + "(integer = " + d[0] + ", fraction = " + d[1] + ")");
                }
                case "Email", "Positive", "PositiveOrZero", "Negative", "NegativeOrZero",
                     "Future", "Past", "FutureOrPresent", "PastOrPresent" -> out.add(a);
                default -> { }
            }
        }
        return out;
    }

    /** The longest text the field accepts (its column's length), or null. */
    public static Integer maxLength(ModelFieldEntity field) {
        for (var v : validationsOf(field)) {
            if ("Size".equals(String.valueOf(v.type()))) {
                var r = size(v.params() == null ? "" : v.params().trim());
                if (r != null && r.max() != null) return r.max();
            }
        }
        return null;
    }

    /**
     * The domain's checks: each a Java condition over {@code this.<field>} that holds when the value is
     * valid, and its message. Only a required check rejects null.
     * {@code primitive} is the field's resolved type (string, integer, decimal, date, datetime, time…).
     */
    public static List<Map<String, Object>> checks(ModelFieldEntity field, String primitive) {
        return rules(field, primitive).stream().map(r -> {
            var check = new LinkedHashMap<String, Object>();
            check.put("java", r.java());
            check.put("expression", r.message());
            check.put("message", r.message());
            return (Map<String, Object>) check;
        }).toList();
    }

    /**
     * One check of a field: its Java, what it says when it does not hold, whether it holds for a value,
     * and a value it refuses (null is a counterexample only if the rule rejects it): what the generated tests are made of.
     */
    record Rule(String java, String message, java.util.function.Predicate<Object> holds, Object refused) {}

    static List<Rule> rules(ModelFieldEntity field, String primitive) {
        var out = new ArrayList<Rule>();
        var x = "this." + field.name();
        var label = field.label() != null && !field.label().isBlank() ? field.label() : field.name();
        var text = "string".equals(primitive) || "email".equals(primitive) || "url".equals(primitive);
        var integer = "integer".equals(primitive);
        var decimal = "decimal".equals(primitive);
        var temporal = List.of("date", "datetime", "time").contains(primitive);
        if (required(field) && !Boolean.TRUE.equals(field.collection())) {
            var kinds = validationsOf(field).stream().map(v -> v.type().name()).toList();
            var present = x + " != null";
            if (text && !field.isEnum() && kinds.contains("NotBlank")) {
                out.add(new Rule(present + " && !" + x + ".isBlank()", label + " must not be blank",
                        value -> value instanceof String s && !s.isBlank(), " "));
            } else if (text && !field.isEnum() && kinds.contains("NotEmpty")) {
                out.add(new Rule(present + " && !" + x + ".isEmpty()", label + " must not be empty",
                        value -> value instanceof String s && !s.isEmpty(), ""));
            } else {
                out.add(new Rule(present, label + " is required", java.util.Objects::nonNull, null));
            }
        }
        for (var v : validationsOf(field)) {
            var p = v.params() == null ? "" : v.params().trim();
            var type = String.valueOf(v.type());
            switch (type) {
                case "Size" -> {
                    var r = size(p);
                    if (r == null || !text) break;
                    if (r.max() != null) addText(out, x + ".length() <= " + r.max(), x, label + ": at most " + r.max() + " characters", v0 -> ((String) v0).length() <= r.max(), r.max() < 200 ? "x".repeat(r.max() + 1) : null);
                    if (r.min() != null) addText(out, x + ".length() >= " + r.min(), x, label + ": at least " + r.min() + " characters", v0 -> ((String) v0).length() >= r.min(), r.min() > 1 && r.min() < 200 ? "x".repeat(r.min() - 1) : null);
                }
                case "Min", "Max", "DecimalMin", "DecimalMax" -> number(p).ifPresent(n -> {
                    var op = type.endsWith("Min") ? ">=" : "<=";
                    var words = type.endsWith("Min") ? "at least " : "at most ";
                    var bound = new java.math.BigDecimal(n);
                    java.util.function.Predicate<Object> within = v0 -> op.equals(">=") ? decimalOf(v0).compareTo(bound) >= 0 : decimalOf(v0).compareTo(bound) <= 0;
                    var beyond = op.equals(">=") ? bound.subtract(java.math.BigDecimal.ONE) : bound.add(java.math.BigDecimal.ONE);
                    if (integer && n.matches("-?\\d+")) add(out, x + " " + op + " " + n, x, label + ": " + words + n, within, integerOf(beyond));
                    else if (decimal) add(out, x + ".compareTo(" + InvariantExpression.decimal(n) + ") " + op + " 0", x, label + ": " + words + n, within, beyond);
                });
                case "Pattern" -> {
                    if (!p.isEmpty() && text && compiles(p)) {
                        addText(out, x + ".matches(\"" + javaString(p) + "\")", x, label + ": does not have the expected format", v0 -> ((String) v0).matches(p), "?".matches(p) ? null : "?");
                    }
                }
                case "Email" -> {
                    if (text) addText(out, x + ".matches(\"^[^@\\\\s]+@[^@\\\\s]+\\\\.[^@\\\\s]+$\")", x, label + ": is not an e-mail address", v0 -> ((String) v0).matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"), "someone@");
                }
                case "Positive", "PositiveOrZero", "Negative", "NegativeOrZero" -> {
                    var op = switch (type) {
                        case "Positive" -> "> 0";
                        case "PositiveOrZero" -> ">= 0";
                        case "Negative" -> "< 0";
                        default -> "<= 0";
                    };
                    var words = switch (type) {
                        case "Positive" -> "must be positive";
                        case "PositiveOrZero" -> "cannot be negative";
                        case "Negative" -> "must be negative";
                        default -> "cannot be positive";
                    };
                    java.util.function.Predicate<Object> sign = v0 -> switch (type) {
                        case "Positive" -> decimalOf(v0).signum() > 0;
                        case "PositiveOrZero" -> decimalOf(v0).signum() >= 0;
                        case "Negative" -> decimalOf(v0).signum() < 0;
                        default -> decimalOf(v0).signum() <= 0;
                    };
                    var refused = java.math.BigDecimal.valueOf(type.startsWith("Positive") ? -1 : 1);
                    if (integer) add(out, x + " " + op, x, label + ": " + words, sign, integerOf(refused));
                    else if (decimal) add(out, x + ".signum() " + op, x, label + ": " + words, sign, refused);
                }
                case "Future", "Past", "FutureOrPresent", "PastOrPresent" -> {
                    if (!temporal) break;
                    var now = switch (primitive) {
                        case "date" -> "java.time.LocalDate.now()";
                        case "time" -> "java.time.LocalTime.now()";
                        default -> "java.time.LocalDateTime.now()";
                    };
                    var cond = switch (type) {
                        case "Future" -> x + ".isAfter(" + now + ")";
                        case "Past" -> x + ".isBefore(" + now + ")";
                        case "FutureOrPresent" -> "!" + x + ".isBefore(" + now + ")";
                        default -> "!" + x + ".isAfter(" + now + ")";
                    };
                    var words = switch (type) {
                        case "Future" -> "must be in the future";
                        case "Past" -> "must be in the past";
                        case "FutureOrPresent" -> "cannot be in the past";
                        default -> "cannot be in the future";
                    };
                    // far away, so that what is past or future today still is when the test runs
                    var past = AggregateSamples.temporal(primitive, false);
                    var future = AggregateSamples.temporal(primitive, true);
                    var ahead = type.startsWith("Future");
                    add(out, cond, x, label + ": " + words, v0 -> v0.toString().compareTo("2100") > 0 == ahead && !primitive.equals("time"),
                            primitive.equals("time") ? null : ahead ? past : future);
                }
                case "Digits" -> {
                    var d = digits(p);
                    if (d == null || !(integer || decimal)) break;
                    var bd = integer ? "java.math.BigDecimal.valueOf(" + x + ")" : x;
                    add(out, "(" + bd + ".precision() - " + bd + ".scale()) <= " + d[0] + " && Math.max(" + bd + ".scale(), 0) <= " + d[1],
                            x, label + ": at most " + d[0] + " integer and " + d[1] + " decimal digits",
                            v0 -> decimalOf(v0).precision() - decimalOf(v0).scale() <= d[0] && Math.max(decimalOf(v0).scale(), 0) <= d[1], null);
                }
                default -> { }
            }
        }
        return out;
    }

    /** A form sends an emptied text as "", not as nothing: it is empty all the same. */
    private static void addText(List<Rule> out, String condition, String x, String message, java.util.function.Predicate<Object> holds, Object refused) {
        add(out, x + ".isBlank() || " + condition, x, message, v -> v.toString().isBlank() || holds.test(v), refused);
    }

    private static void add(List<Rule> out, String condition, String x, String message, java.util.function.Predicate<Object> holds, Object refused) {
        out.add(new Rule(x + " == null || " + (condition.contains("&&") ? "(" + condition + ")" : condition), message, v -> v == null || holds.test(v), refused));
    }

    private static java.math.BigDecimal decimalOf(Object value) {
        return value instanceof java.math.BigDecimal d ? d : new java.math.BigDecimal(String.valueOf(value));
    }

    /** A whole number that fits in an Integer, or none. */
    private static Integer integerOf(java.math.BigDecimal value) {
        try {
            return value.intValueExact();
        } catch (ArithmeticException e) {
            return null;
        }
    }

    /**
     * The same validations as JSON Schema keywords, for the generated OpenAPI: what the jakarta
     * annotations of {@link #annotations} enforce at the REST border, so the contract and the code agree
     * ({@code minLength}/{@code maxLength}, {@code pattern}, {@code format: email}, {@code minimum}/
     * {@code maximum}). {@code text} says whether the field travels as a string.
     */
    public static Map<String, Object> jsonSchema(ModelFieldEntity field, boolean text) {
        var out = new LinkedHashMap<String, Object>();
        for (var v : validationsOf(field)) {
            var p = v.params() == null ? "" : v.params().trim();
            switch (String.valueOf(v.type())) {
                case "Size" -> {
                    var r = size(p);
                    if (r != null && text) {
                        if (r.min() != null) out.put("minLength", r.min());
                        if (r.max() != null) out.put("maxLength", r.max());
                    }
                }
                case "NotBlank", "NotEmpty" -> { if (text) out.putIfAbsent("minLength", 1); }
                case "Pattern" -> { if (text && !p.isEmpty() && compiles(p)) out.put("pattern", p); }
                case "Email" -> { if (text) out.put("format", "email"); }
                // as annotations(): Min/Max only with a whole number
                case "Min" -> number(p).filter(n -> !text && n.matches("-?\\d+")).ifPresent(n -> out.put("minimum", numeric(n)));
                case "Max" -> number(p).filter(n -> !text && n.matches("-?\\d+")).ifPresent(n -> out.put("maximum", numeric(n)));
                case "DecimalMin" -> number(p).filter(n -> !text).ifPresent(n -> out.put("minimum", numeric(n)));
                case "DecimalMax" -> number(p).filter(n -> !text).ifPresent(n -> out.put("maximum", numeric(n)));
                case "Positive" -> { if (!text) { out.put("minimum", 0); out.put("exclusiveMinimum", true); } }
                case "PositiveOrZero" -> { if (!text) out.put("minimum", 0); }
                case "Negative" -> { if (!text) { out.put("maximum", 0); out.put("exclusiveMaximum", true); } }
                case "NegativeOrZero" -> { if (!text) out.put("maximum", 0); }
                default -> { }
            }
        }
        return out;
    }

    /** Whether a value is required: NotNull, NotEmpty or NotBlank. */
    public static boolean required(ModelFieldEntity field) {
        return validationsOf(field).stream().map(v -> String.valueOf(v.type()))
                .anyMatch(t -> t.equals("NotNull") || t.equals("NotEmpty") || t.equals("NotBlank"));
    }

    private static Number numeric(String n) {
        return n.contains(".") ? (Number) new java.math.BigDecimal(n) : (Number) Long.valueOf(n);
    }

    private static List<ModelFieldValidationEntity> validationsOf(ModelFieldEntity field) {
        return field == null || field.validations() == null ? List.of()
                : field.validations().stream().filter(v -> v != null && v.type() != null).toList();
    }

    private record Range(Integer min, Integer max) {}

    private static Range size(String p) {
        if (p.isEmpty()) return null;
        var m = Pattern.compile("^(\\d+)\\s*\\.\\.\\s*(\\d+)$").matcher(p);
        if (m.matches()) return new Range(Integer.valueOf(m.group(1)), Integer.valueOf(m.group(2)));
        if (p.matches("\\d+")) return new Range(null, Integer.valueOf(p));
        Integer min = null, max = null;
        for (var part : p.split("[,;]")) {
            var kv = part.split("=");
            if (kv.length != 2 || !kv[1].trim().matches("\\d+")) continue;
            if (kv[0].trim().equals("min")) min = Integer.valueOf(kv[1].trim());
            if (kv[0].trim().equals("max")) max = Integer.valueOf(kv[1].trim());
        }
        return min == null && max == null ? null : new Range(min, max);
    }

    private static java.util.Optional<String> number(String p) {
        var v = p.contains("=") ? p.substring(p.indexOf('=') + 1).trim() : p;
        return v.matches("-?\\d+(\\.\\d+)?") ? java.util.Optional.of(v) : java.util.Optional.empty();
    }

    private static int[] digits(String p) {
        var nums = new ArrayList<Integer>();
        Integer integer = null, fraction = null;
        for (var part : p.split("[,;]")) {
            var kv = part.split("=");
            var value = (kv.length == 2 ? kv[1] : kv[0]).trim();
            if (!value.matches("\\d+")) continue;
            if (kv.length == 2 && kv[0].trim().equals("integer")) integer = Integer.valueOf(value);
            else if (kv.length == 2 && kv[0].trim().equals("fraction")) fraction = Integer.valueOf(value);
            else nums.add(Integer.valueOf(value));
        }
        if (integer == null && !nums.isEmpty()) integer = nums.remove(0);
        if (fraction == null && !nums.isEmpty()) fraction = nums.remove(0);
        return integer == null ? null : new int[] {integer, fraction == null ? 0 : fraction};
    }

    private static boolean compiles(String regex) {
        try {
            Pattern.compile(regex);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String javaString(String s) {
        return TemplateEscapes.javaString(s);
    }

    private static String join(String... parts) {
        return String.join(", ", java.util.Arrays.stream(parts).filter(java.util.Objects::nonNull).toList());
    }
}
