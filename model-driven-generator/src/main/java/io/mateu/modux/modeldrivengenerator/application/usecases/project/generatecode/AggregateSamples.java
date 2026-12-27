package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Values for the generated tests of an aggregate: one set its rules accept, and, for each rule, one it
 * refuses for that rule and no other. Its rules are those the domain checks by itself: the validations
 * of the fields and what is written in the language of {@link InvariantExpression}, which is evaluated
 * here as its Java would. No sample at all is better than one that may not hold: with a rule that cannot
 * be evaluated (today, a state's attributes, a function) there is none.
 */
final class AggregateSamples {

    /** One of a closed list of values: the constant and its class. */
    record Constant(String javaClass, String name) {}

    /** A field as the aggregate takes it; {@code type}: a primitive type, {@code enum:Class:A,B}, or null when it is left empty. */
    record Field(String name, String type, List<FieldConstraints.Rule> rules, Object fixed) {}

    record Condition(String expression, String message) {}

    /** Values in the order of the fields, as Java. */
    record Refusal(String method, String message, List<String> values) {}

    record Samples(List<String> values, List<String> commandValues, List<Refusal> refusals) {
        /** As the templates read it. */
        Map<String, Object> asMap() {
            return Map.of("values", values, "commandValues", commandValues, "refusals",
                    refusals.stream().map(r -> Map.of("method", r.method(), "message", r.message(), "values", r.values())).toList());
        }
    }

    /** How many combinations are tried before giving up. */
    private static final int ENOUGH = 20_000;

    private final List<Field> fields;
    private final Map<String, String> types = new HashMap<>();
    private final List<Condition> conditions;

    private AggregateSamples(List<Field> fields, List<Condition> conditions) {
        this.fields = fields;
        this.conditions = conditions;
        fields.forEach(f -> { if (f.type() != null) types.put(f.name(), f.type()); });
    }

    static Optional<Samples> of(List<Field> fields, List<Condition> conditions) {
        try {
            return new AggregateSamples(fields, conditions).samples();
        } catch (IllegalArgumentException cannotBeEvaluated) {
            return Optional.empty();
        }
    }

    /** A date (or date-time, or time) that is past, or future, whenever the test runs. */
    static Object temporal(String type, boolean future) {
        var date = LocalDate.of(future ? 2999 : 1999, 1, 15);
        return switch (type) { case "date" -> date; case "datetime" -> date.atTime(10, 0); default -> LocalTime.of(10, 0); };
    }

    private Optional<Samples> samples() {
        var candidates = new LinkedHashMap<String, List<Object>>();
        for (var f : fields) candidates.put(f.name(), candidatesOf(f));
        if (candidates.values().stream().anyMatch(List::isEmpty)) return Optional.empty();
        var named = new LinkedHashSet<String>();
        for (var c : conditions) named.addAll(fieldsIn(c));
        var valid = new HashMap<String, Object>();
        candidates.forEach((name, values) -> valid.put(name, values.getFirst()));
        var found = search(List.copyOf(named), candidates, valid, v -> conditions.stream().allMatch(c -> holds(c, v)));
        if (found == null) return Optional.empty();
        var refusals = new ArrayList<Refusal>();
        var methods = new LinkedHashSet<String>();
        for (var f : fields) for (var rule : f.rules()) {
            if (f.type() == null || f.fixed() != null) continue;
            // refused by this validation and by no other
            var refused = alike(rule.refused()).filter(v -> f.rules().stream().allMatch(o -> o.holds().test(v) != (o == rule))).toList();
            if (refused.isEmpty()) continue;
            var values = new HashMap<>(found);
            values.put(f.name(), refused.getFirst());
            if (!conditions.stream().allMatch(c -> holds(c, values))) continue;
            refusals.add(new Refusal(method(rule.message(), methods), rule.message(), java(values)));
        }
        for (var c : conditions) {
            var values = search(List.copyOf(fieldsIn(c)), candidates, found,
                    v -> !holds(c, v) && conditions.stream().allMatch(o -> o == c || holds(o, v)));
            if (values != null) refusals.add(new Refusal(method(c.message(), methods), c.message(), java(values)));
        }
        return Optional.of(new Samples(java(found), fields.stream().map(f -> command(found.get(f.name()))).toList(), refusals));
    }

    /** A text that is too long, or too short, is so in capitals and in figures too: another validation may only take those. */
    private static java.util.stream.Stream<Object> alike(Object refused) {
        return refused instanceof String s && s.matches("x+") ? java.util.stream.Stream.of(s, s.toUpperCase(Locale.ROOT), s.replace('x', '1'))
                : java.util.stream.Stream.of(refused);
    }

    /** The first combination of the values of {@code names} that {@code wanted} takes, the rest as they are; null when there is none. */
    private static Map<String, Object> search(List<String> names, Map<String, List<Object>> candidates, Map<String, Object> from,
                                              Predicate<Map<String, Object>> wanted) {
        var values = new HashMap<>(from);
        var at = new int[names.size()];
        for (int tries = 0; tries < ENOUGH; tries++) {
            for (int i = 0; i < at.length; i++) values.put(names.get(i), candidates.get(names.get(i)).get(at[i]));
            if (wanted.test(values)) return values;
            int i = 0;
            while (i < at.length && ++at[i] == candidates.get(names.get(i)).size()) at[i++] = 0;
            if (i == at.length) return null;
        }
        return null;
    }

    /** What a field can be, the most natural first and nothing last: all of it valid for its own validations. */
    private List<Object> candidatesOf(Field f) {
        var out = new LinkedHashSet<Object>();
        if (f.fixed() != null) return List.of(f.fixed());
        if (f.type() != null) {
            var literals = new ArrayList<String>();
            for (var c : conditions) if (fieldsIn(c).contains(f.name())) literals.addAll(InvariantExpression.tokens(c.expression()));
            switch (f.type()) {
                case "string" -> {
                    out.addAll(List.of("sample", "someone@example.com", "1", "12", "123", "1234", "12345", "123456789", "A", "AB", "ABC", "AB1", "AB-1", "ABC-123", "a", "abc", "sample text"));
                    for (var r : f.rules()) if (r.refused() instanceof String s) {
                        out.add(s + "x");
                        if (s.length() > 1) out.add(s.substring(1));
                    }
                    literals.stream().filter(l -> l.startsWith("'")).map(l -> l.substring(1)).forEach(out::add);
                }
                case "integer", "decimal" -> {
                    var numbers = new ArrayList<BigDecimal>();
                    numbers.add(BigDecimal.ONE);
                    numbers.add(BigDecimal.TEN);
                    literals.stream().filter(l -> l.matches("-?\\d+(\\.\\d+)?")).map(BigDecimal::new).forEach(numbers::add);
                    f.rules().stream().filter(r -> r.refused() != null).map(r -> new BigDecimal(r.refused().toString())).forEach(numbers::add);
                    for (var n : List.copyOf(numbers)) { numbers.add(n.add(BigDecimal.ONE)); numbers.add(n.subtract(BigDecimal.ONE)); }
                    numbers.add(BigDecimal.ZERO);
                    for (var n : numbers) {
                        if (f.type().equals("decimal")) out.add(n);
                        else if (n.stripTrailingZeros().scale() <= 0 && n.abs().compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) <= 0) out.add(n.intValueExact());
                    }
                }
                case "bool" -> out.addAll(List.of(true, false));
                case "date", "datetime", "time" -> {
                    var days = new ArrayList<Object>(List.of(f.type().equals("time") ? LocalTime.of(10, 0) : LocalDate.of(2027, 1, 15)));
                    if (f.type().equals("datetime")) days.set(0, LocalDate.of(2027, 1, 15).atTime(10, 0));
                    days.add(temporal(f.type(), true));
                    days.add(temporal(f.type(), false));
                    literals.stream().filter(l -> l.startsWith("'")).forEach(l -> days.add(parsed(f.type(), l.substring(1))));
                    for (var d : List.copyOf(days)) { days.add(moved(d, 1)); days.add(moved(d, -1)); }
                    out.addAll(days);
                }
                default -> {
                    if (f.type().startsWith("enum:"))
                        for (var name : f.type().split(":", -1)[2].split(",")) out.add(new Constant(InvariantExpression.enumClass(f.type()), name));
                }
            }
        }
        out.removeIf(v -> f.rules().stream().anyMatch(r -> !r.holds().test(v)));
        var list = new ArrayList<Object>(out);
        if (f.rules().stream().allMatch(rule -> rule.holds().test(null))) list.add(null);
        return list;
    }

    private static Object moved(Object value, int by) {
        return switch (value) {
            case LocalDate d -> d.plusDays(by);
            case LocalDateTime d -> d.plusDays(by);
            default -> ((LocalTime) value).plusHours(by);
        };
    }

    private static Object parsed(String type, String text) {
        try {
            return switch (type) { case "date" -> LocalDate.parse(text); case "time" -> LocalTime.parse(text); default -> LocalDateTime.parse(text); };
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("not a " + type + ": " + text);
        }
    }

    private Set<String> fieldsIn(Condition c) {
        var names = new LinkedHashSet<String>();
        for (var t : InvariantExpression.tokens(c.expression())) {
            var name = t.replaceFirst("\\.(isBlank|isEmpty)$", "");
            if (types.containsKey(name)) names.add(name);
        }
        return names;
    }

    // ---- as Java -------------------------------------------------------------

    private List<String> java(Map<String, Object> values) {
        return fields.stream().map(f -> java(values.get(f.name()))).toList();
    }

    private static String java(Object value) {
        return switch (value) {
            case null -> "null";
            case String s -> TemplateEscapes.javaStringLiteral(s);
            case Constant c -> c.javaClass() + "." + c.name();
            case BigDecimal d -> "new java.math.BigDecimal(\"" + d.toPlainString() + "\")";
            case LocalDate d -> "java.time.LocalDate.parse(\"" + d + "\")";
            case LocalDateTime d -> "java.time.LocalDateTime.parse(\"" + d + "\")";
            case LocalTime d -> "java.time.LocalTime.parse(\"" + d + "\")";
            default -> String.valueOf(value);
        };
    }

    /** A command takes the name of a constant, as a form or a request sends it. */
    private static String command(Object value) {
        return value instanceof Constant c ? TemplateEscapes.javaStringLiteral(c.name()) : java(value);
    }

    /** The name of the test, from what the rule says. */
    private static String method(String message, Set<String> taken) {
        var words = Normalizer.normalize(message, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        var name = "refuses_" + (words.isEmpty() ? "it" : words.length() > 80 ? words.substring(0, 80) : words);
        var free = name;
        for (int n = 2; !taken.add(free); n++) free = name + "_" + n;
        return free;
    }

    // ---- the language of InvariantExpression, over values ---------------------

    private boolean holds(Condition c, Map<String, Object> values) {
        var reading = new Reading(InvariantExpression.tokens(c.expression()), values);
        var result = truth(reading.or());
        if (reading.pos != reading.tokens.size()) throw new IllegalArgumentException("not read whole: " + c.expression());
        return result;
    }

    private record Term(Object value, String type, String raw) {
        boolean literal() { return raw != null; }
    }

    private static Term truth(boolean value) {
        return new Term(value, "bool", null);
    }

    private static boolean truth(Term t) {
        if (!"bool".equals(t.type())) throw new IllegalArgumentException("not a condition");
        return Boolean.TRUE.equals(t.value());
    }

    private final class Reading {
        final List<String> tokens;
        final Map<String, Object> values;
        int pos;

        Reading(List<String> tokens, Map<String, Object> values) {
            this.tokens = tokens;
            this.values = values;
        }

        boolean accept(String... options) {
            if (pos == tokens.size()) return false;
            for (var o : options) if (o.equalsIgnoreCase(tokens.get(pos))) { pos++; return true; }
            return false;
        }

        String next() {
            if (pos == tokens.size()) throw new IllegalArgumentException("it ends too soon");
            return tokens.get(pos++);
        }

        // both sides are always read: what is not needed for the answer has to be walked over
        Term or() {
            var left = and();
            while (accept("or", "||")) left = truth(truth(left) | truth(and()));
            return left;
        }

        Term and() {
            var left = not();
            while (accept("and", "&&")) left = truth(truth(left) & truth(not()));
            return left;
        }

        Term not() {
            return accept("not", "!") ? truth(!truth(not())) : comparison();
        }

        Term comparison() {
            var left = operand();
            if (accept("is")) {
                boolean negated = accept("not");
                var empty = switch (next().toLowerCase(Locale.ROOT)) {
                    case "empty" -> left.value() == null || left.value().toString().isBlank();
                    case "null" -> left.value() == null;
                    default -> throw new IllegalArgumentException("is what?");
                };
                return truth(negated != empty);
            }
            if (pos < tokens.size() && List.of("==", "=", "!=", "<>", "<", "<=", ">", ">=").contains(tokens.get(pos))) {
                var op = next();
                return truth(compare(left, op, operand()));
            }
            return left;
        }

        Term operand() {
            var t = next();
            if (t.equals("(")) {
                var inner = or();
                if (!accept(")")) throw new IllegalArgumentException("missing )");
                return inner;
            }
            if (t.startsWith("'")) return new Term(null, "text", t.substring(1));
            if (t.equalsIgnoreCase("null")) return new Term(null, "null", t);
            if (t.equalsIgnoreCase("true") || t.equalsIgnoreCase("false")) return new Term(null, "word", t.toLowerCase(Locale.ROOT));
            if (t.matches("-?\\d+(\\.\\d+)?")) return new Term(null, "number", t);
            var name = t.replaceFirst("\\.(isBlank|isEmpty)$", "");
            if (!name.equals(t) && "string".equals(types.get(name)) && accept("(") && accept(")")) {
                var text = (String) values.get(name);
                return truth(text == null || (t.endsWith("isBlank") ? text.isBlank() : text.isEmpty()));
            }
            if (types.containsKey(t)) return new Term(values.get(t), types.get(t), null);
            return new Term(null, "word", t);
        }

        boolean compare(Term left, String op, Term right) {
            var equality = List.of("==", "=", "!=", "<>").contains(op);
            var same = op.equals("==") || op.equals("=");
            if ("null".equals(left.type()) || "null".equals(right.type())) {
                if (!equality) throw new IllegalArgumentException("ordering with null");
                return same == (("null".equals(left.type()) ? right : left).value() == null);
            }
            if (left.literal() && right.literal()) throw new IllegalArgumentException("two literals");
            var type = left.literal() ? right.type() : left.type();
            var a = left.literal() ? read(left.raw(), type) : left.value();
            var b = right.literal() ? read(right.raw(), type) : right.value();
            if (equality) return same == Objects.equals(a, b);
            // an ordering with an empty side holds
            if (a == null || b == null) return true;
            var order = compared(a, b);
            return switch (op) { case "<" -> order < 0; case "<=" -> order <= 0; case ">" -> order > 0; default -> order >= 0; };
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private int compared(Object a, Object b) {
            if (a.getClass() != b.getClass() || !(a instanceof Comparable first)) throw new IllegalArgumentException("no order");
            return first.compareTo(b);
        }

        private Object read(String raw, String type) {
            if (type.startsWith("enum:")) {
                InvariantExpression.enumConstant(type, raw);
                return new Constant(InvariantExpression.enumClass(type), raw);
            }
            return switch (type) {
                case "string" -> raw;
                case "integer" -> Integer.valueOf(raw);
                case "decimal" -> new BigDecimal(raw);
                case "bool" -> {
                    if (!raw.equals("true") && !raw.equals("false")) throw new IllegalArgumentException("true/false expected");
                    yield Boolean.valueOf(raw);
                }
                case "date", "datetime", "time" -> parsed(type, raw);
                default -> throw new IllegalArgumentException("unsupported type " + type);
            };
        }
    }
}
