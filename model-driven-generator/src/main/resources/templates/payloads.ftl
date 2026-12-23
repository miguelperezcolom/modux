package ${project.packageName}.${module.slug}.application.mappers;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.PropertyAccessor;
import org.springframework.expression.TypedValue;
import org.springframework.expression.spel.SpelEvaluationException;
import org.springframework.expression.spel.SpelMessage;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What comes from outside (a message, a row of somebody else's table) read as the model it is, and back:
 * what the mappers of this module need to translate anything they are given. Names match ignoring case
 * and what is not a letter or a digit ({@code precio_unitario} is {@code precioUnitario}); a list can come as such or as JSON text.
 */
public final class Payloads {

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private Payloads() {
    }

    /** The value as that record; null when there is none. */
    public static <T extends Record> T read(Object value, Class<T> type) {
        return type.cast(as(value, type));
    }

    /** The value, a list or the JSON text of one, as records of that type. */
    public static <T extends Record> List<T> list(Object value, Class<T> type) {
        var items = value instanceof String s ? s.isBlank() ? null : parse(s, List.class) : value;
        return items == null ? null : ((List<?>) items).stream().map(i -> read(i, type)).toList();
    }

    /** The JSON of an object, by field. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> row(String json) {
        return new LinkedHashMap<>((Map<String, Object>) parse(json, Map.class));
    }

    /**
     * What a row says once it is translated: the fields of the model it is translated to over its own.
     *
     * @param fields the names of the fields of {@code translated}, in its order
     * @param byName the ones no rule fills: unless something else did, they are what the row calls the same
     */
    public static Map<String, Object> with(Object row, Record translated, List<String> fields, Set<String> byName) {
        var out = new LinkedHashMap<String, Object>();
        var components = translated.getClass().getRecordComponents();
        for (int i = 0; i < components.length; i++) {
            var value = get(translated, components[i]);
            out.put(fields.get(i), value == null && byName.contains(fields.get(i)) ? get((Map<?, ?>) row, fields.get(i)) : value);
        }
        ((Map<?, ?>) row).forEach((k, v) -> {
            if (out.keySet().stream().noneMatch(f -> plain(f).equals(plain(k)))) out.put(String.valueOf(k), v);
        });
        return out;
    }

    // ---- the changes of a captured table -----------------------------------------------

    /**
     * What happened to a row of a captured table.
     *
     * @param row     what it says now, or what it said when it was deleted (its key at least)
     * @param kind    CREATED, UPDATED, DELETED, or EXISTING for what was already there the first time
     * @param at      when, in its database; null when it does not say
     * @param missing the long columns that did not change, whose value the log of the database does not have
     */
    public record Change(Map<String, Object> row, String kind, LocalDateTime at, Set<String> missing) {
        public boolean deleted() {
            return kind.equals("DELETED");
        }

        public boolean existing() {
            return kind.equals("EXISTING");
        }

        /** Whether the change says what those columns have; none given, whether it says it of all. */
        public boolean knows(String... columns) {
            return columns.length == 0 ? missing.isEmpty() : Arrays.stream(columns).noneMatch(c -> missing.contains(plain(c)));
        }
    }

    /** @param kindField, atField the fields of the row's model that say what happened and when; null when none does */
    public static Change change(String json, String kindField, String atField) {
        var row = row(json);
        var deleted = "true".equals(String.valueOf(row.get("__deleted")));
        var kind = deleted ? "DELETED" : switch (String.valueOf(row.get("__op"))) {
            case "c" -> "CREATED";
            case "r" -> "EXISTING";
            case "d" -> "DELETED";
            default -> "UPDATED";
        };
        var at = dateTime(row.get("__source_ts_ms"));
        row.keySet().removeIf(k -> k.startsWith("__"));
        var missing = row.entrySet().stream().filter(e -> "__debezium_unavailable_value".equals(e.getValue())).map(e -> plain(e.getKey())).collect(Collectors.toSet());
        row.values().removeIf("__debezium_unavailable_value"::equals);
        if (kindField != null) row.put(kindField, kind);
        if (atField != null) row.put(atField, at);
        return new Change(row, kind, at, missing);
    }

    // ---- values as a model has them ----------------------------------------------------

    private static Object as(Object value, Type type) {
        if (value == null) return null;
        if (type instanceof ParameterizedType list) {
            var items = value instanceof String s ? s.isBlank() ? null : parse(s, List.class) : value;
            return items == null ? null : ((List<?>) items).stream().map(i -> as(i, list.getActualTypeArguments()[0])).toList();
        }
        var wanted = (Class<?>) type;
        if (wanted.isInstance(value)) return value;
        if (wanted == String.class) return text(value);
        if (wanted == Integer.class) return integer(value);
        if (wanted == BigDecimal.class) return num(value);
        if (wanted == Boolean.class) return bool(value);
        if (wanted == LocalDate.class) return date(value);
        if (wanted == LocalDateTime.class) return dateTime(value);
        if (wanted == LocalTime.class) return time(value);
        if (!wanted.isRecord()) return JSON.convertValue(value, wanted);
        var row = value instanceof Map<?, ?> m ? m : value instanceof Record r ? fields(r) : parse(String.valueOf(value), Map.class);
        var components = wanted.getRecordComponents();
        try {
            var constructor = wanted.getDeclaredConstructor(Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new));
            return constructor.newInstance(Arrays.stream(components).map(c -> as(get(row, c.getName()), c.getGenericType())).toArray());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("It cannot be read as " + wanted.getSimpleName(), e);
        }
    }

    private static Map<String, Object> fields(Record record) {
        var out = new LinkedHashMap<String, Object>();
        for (var c : record.getClass().getRecordComponents()) out.put(c.getName(), get(record, c));
        return out;
    }

    private static Object get(Record record, RecordComponent component) {
        try {
            return component.getAccessor().invoke(record);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The value of a field: same name ignoring case and underscores; a reference may come as {@code cliente} or {@code clienteId}. */
    public static Object get(Map<?, ?> row, String name) {
        var wanted = plain(name);
        for (var called : wanted.endsWith("id") ? List.of(wanted, wanted.substring(0, wanted.length() - 2)) : List.of(wanted, wanted + "id")) {
            for (var e : row.entrySet()) if (plain(e.getKey()).equals(called)) return e.getValue();
        }
        return null;
    }

    public static boolean has(Map<?, ?> row, String name) {
        return row.keySet().stream().anyMatch(k -> plain(k).equals(plain(name)));
    }

    private static String plain(Object name) {
        return String.valueOf(name).chars().filter(Character::isLetterOrDigit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().toLowerCase(java.util.Locale.ROOT);
    }

    /** As text; what has something inside, as JSON. */
    public static String text(Object value) {
        return value == null ? null : value instanceof Map<?, ?> || value instanceof List<?> || value instanceof Record ? json(value) : String.valueOf(value);
    }

    /** A whole number: a counter, a version; of a moment, its microseconds. */
    public static Long number(Object value) {
        if (value == null || String.valueOf(value).isBlank()) return null;
        try {
            return num(value).longValue();
        } catch (NumberFormatException e) {
            return java.time.temporal.ChronoUnit.MICROS.between(LocalDateTime.of(1970, 1, 1, 0, 0), dateTime(value));
        }
    }

    /** What a database sends as text, as the number it is. */
    public static BigDecimal num(Object value) {
        return value == null || String.valueOf(value).isBlank() ? null : new BigDecimal(String.valueOf(value));
    }

    public static Integer integer(Object value) {
        var number = num(value);
        return number == null ? null : number.intValue();
    }

    public static Boolean bool(Object value) {
        return value == null ? null : value instanceof Number n ? n.intValue() != 0 : Boolean.valueOf(text(value));
    }

    public static LocalDate date(Object value) {
        return value == null ? null : value instanceof LocalDate d ? d : moment(value, true).toLocalDate();
    }

    public static LocalDateTime dateTime(Object value) {
        return value == null ? null : value instanceof LocalDateTime d ? d : moment(value, false);
    }

    public static LocalTime time(Object value) {
        return value == null ? null : value instanceof LocalTime t ? t : value instanceof Number n ? LocalTime.ofNanoOfDay(n.longValue() * 1_000_000)
                : LocalTime.parse(text(value).replaceAll("(Z|[+-]\\d\\d:\\d\\d)$", ""));
    }

    /** A captured day comes as days since 1970, a moment as milliseconds; one with a time zone, as text. */
    private static LocalDateTime moment(Object value, boolean day) {
        if (value instanceof Number n) {
            // more days than any date has: it was a moment, and the field keeps its day
            return day && Math.abs(n.longValue()) < 5_000_000 ? LocalDate.ofEpochDay(n.longValue()).atStartOfDay()
                    : LocalDateTime.ofInstant(Instant.ofEpochMilli(n.longValue()), ZoneOffset.UTC);
        }
        if (value instanceof java.sql.Timestamp t) return t.toLocalDateTime();
        if (value instanceof LocalDate d) return d.atStartOfDay();
        if (value instanceof LocalDateTime d) return d;
        var text = String.valueOf(value).replace(' ', 'T');
        return text.length() == 10 ? LocalDate.parse(text).atStartOfDay()
                : text.matches(".*(Z|[+-]\\d\\d:\\d\\d)$") ? OffsetDateTime.parse(text).atZoneSameInstant(ZoneOffset.UTC).toLocalDateTime()
                : LocalDateTime.parse(text);
    }

    // ---- what a condition or a value written in the model is worth -------------------------

    private static final SpelExpressionParser PARSER = new SpelExpressionParser();
    private static final EvaluationContext CONTEXT = context();

    /** What an expression is worth; null when it asks something of what is not there. */
    public static Object value(String expression, Map<String, Object> data) {
        try {
            return PARSER.parseExpression(expression).getValue(CONTEXT, data);
        } catch (SpelEvaluationException e) {
            if (e.getMessageCode() == SpelMessage.PROPERTY_OR_FIELD_NOT_READABLE_ON_NULL || e.getMessageCode() == SpelMessage.METHOD_CALL_ON_NULL_OBJECT_NOT_ALLOWED) return null;
            throw new IllegalStateException("«" + expression + "» cannot be worked out: " + e.getMessage(), e);
        }
    }

    /** Whether a message fulfils a condition over its fields, called as such or as {@code event.field}. */
    public static boolean holds(String condition, Map<String, Object> message) {
        var data = new LinkedHashMap<String, Object>(message);
        data.putIfAbsent("event", message);
        return Boolean.TRUE.equals(value(condition, data));
    }

    /** {@code #sum(lineas, 'importe')}. */
    public static BigDecimal sum(Object rows, String field) {
        return ((List<?>) rows).stream().map(r -> num(get((Map<?, ?>) r, field))).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Only data can be read from an expression: no classes, beans or constructors. */
    private static EvaluationContext context() {
        try {
            var context = SimpleEvaluationContext.forPropertyAccessors(new Columns()).withInstanceMethods().build();
            context.setVariable("num", Payloads.class.getMethod("num", Object.class));
            context.setVariable("sum", Payloads.class.getMethod("sum", Object.class, String.class));
            return context;
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code pedido.num_lineas}, {@code pedido.numLineas} and {@code pedido.NUM_LINEAS} are the same column. */
    private static final class Columns implements PropertyAccessor {
        @Override
        public Class<?>[] getSpecificTargetClasses() {
            return new Class<?>[]{Map.class};
        }

        @Override
        public boolean canRead(EvaluationContext context, Object target, String name) {
            return target instanceof Map<?, ?> row && has(row, name);
        }

        @Override
        public TypedValue read(EvaluationContext context, Object target, String name) {
            return new TypedValue(get((Map<?, ?>) target, name));
        }

        @Override
        public boolean canWrite(EvaluationContext context, Object target, String name) {
            return false;
        }

        @Override
        public void write(EvaluationContext context, Object target, String name, Object value) {
            throw new UnsupportedOperationException();
        }
    }

    private static <T> T parse(String text, Class<T> type) {
        try {
            return JSON.readValue(text, type);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("It is not JSON: " + e.getOriginalMessage(), e);
        }
    }

    public static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
