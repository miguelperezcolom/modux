package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.MappingTransform;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The closed catalog of mapping transformations ({@link MappingTransform}) in Java: what the
 * generated mapper writes for each, and what makes one invalid (the lint's {@code mapping-transform}).
 * One place for both, so what the lint accepts is exactly what generates.
 *
 * <p>Expressions read the source DTO, a record, as {@code source}; every transformation is
 * null-safe (an empty source gives an empty target, except {@code CONSTANT} and {@code DEFAULT}).
 */
public final class MappingTransforms {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_]*)}");

    /**
     * How a LOOKUP without an equivalent fails, as written here; the generator swaps it for the
     * service's own business error ({@link #rejectingWith}), so the caller gets a 400 with the code.
     */
    static final String UNKNOWN_CODE = "throw new IllegalArgumentException(\"No equivalent for code \" + ";

    private MappingTransforms() {}

    /** {@code assignment} with an unknown code failing through {@code factory} ("x.BusinessRuleException.invalid"). */
    public static String rejectingWith(String assignment, String factory) {
        return assignment.replace(UNKNOWN_CODE, "throw " + factory + "(\"No equivalent for code \" + ");
    }

    /**
     * What is wrong with a transformation, or empty when it generates. {@code sourceField} is the
     * rule's source field (null when the rule has none); {@code sourceFields} the source model's.
     */
    public static Optional<String> problem(MappingTransform transform, String argument, ModelFieldEntity sourceField,
                                           FieldDataType targetType, List<ModelFieldEntity> sourceFields) {
        var arg = argument == null ? "" : argument;
        switch (transform) {
            case FORMAT_DATE, PARSE_DATE -> {
                if (arg.isBlank()) return Optional.of(transform + " needs the date pattern as argument (yyyyMMdd, dd/MM/yyyy…)");
                try {
                    DateTimeFormatter.ofPattern(arg);
                } catch (IllegalArgumentException e) {
                    return Optional.of("'" + arg + "' is not a date pattern: " + e.getMessage());
                }
                if (sourceField == null) return Optional.of(transform + " transforms the rule's source field: set sourceFieldId");
                if (transform == MappingTransform.FORMAT_DATE && !isDate(sourceField.type())) {
                    return Optional.of("FORMAT_DATE needs a date or dateTime source field; '" + sourceField.name() + "' is " + sourceField.type());
                }
                if (transform == MappingTransform.PARSE_DATE && !isDate(targetType)) {
                    return Optional.of("PARSE_DATE gives a date or dateTime: the target field must be one");
                }
            }
            case SCALE -> {
                try {
                    Integer.parseInt(arg.strip());
                } catch (NumberFormatException e) {
                    return Optional.of("SCALE needs a power of ten as argument (2: euros to cents, -2: cents to euros); got '" + arg + "'");
                }
                if (sourceField == null) return Optional.of("SCALE transforms the rule's source field: set sourceFieldId");
                if (!isNumber(sourceField.type())) return Optional.of("SCALE needs a numeric source field; '" + sourceField.name() + "' is " + sourceField.type());
            }
            case TEMPLATE -> {
                if (arg.isBlank()) return Optional.of("TEMPLATE needs the text as argument, with fields in braces: 'Reserva {localizador}'");
                var names = sourceFields.stream().map(ModelFieldEntity::name).toList();
                var m = PLACEHOLDER.matcher(arg);
                while (m.find()) {
                    if (!names.contains(m.group(1))) return Optional.of("TEMPLATE names {" + m.group(1) + "}, which is not a field of the source model");
                }
            }
            case CONSTANT, DEFAULT -> {
                if (argument == null) return Optional.of(transform + " needs the value as argument");
                if (transform == MappingTransform.DEFAULT && sourceField == null) return Optional.of("DEFAULT completes the rule's source field: set sourceFieldId");
                if (constant(arg, targetType) == null) return Optional.of("'" + arg + "' is not a value of the target's type (" + targetType + ")");
            }
            case LOOKUP -> {
                if (sourceField == null) return Optional.of("LOOKUP translates the rule's source field: set sourceFieldId");
                var table = lookupTable(arg);
                if (table == null || table.isEmpty()) {
                    return Optional.of("LOOKUP needs its table as argument: 'DBL=DBLK; SGL=SNGK' (and '*=X' for any other code)");
                }
                for (var value : table.values()) {
                    if (constant(value, targetType) == null) return Optional.of("'" + value + "' is not a value of the target's type (" + targetType + ")");
                }
            }
            case UPPER, LOWER, TRIM -> {
                if (sourceField == null) return Optional.of(transform + " transforms the rule's source field: set sourceFieldId");
            }
        }
        return Optional.empty();
    }

    /** The Java expression that fills the target, assuming {@link #problem} found nothing. */
    public static String java(MappingTransform transform, String argument, ModelFieldEntity sourceField,
                              FieldDataType targetType) {
        return java(transform, argument, sourceField,
                sourceField == null ? "null" : "source." + JavaNames.safe(sourceField.name()) + "()", targetType);
    }

    /** The same, reading the source field through {@code read} (a nested path, see {@link MappingPaths}). */
    public static String java(MappingTransform transform, String argument, ModelFieldEntity sourceField,
                              String read, FieldDataType targetType) {
        var arg = argument == null ? "" : argument;
        return switch (transform) {
            case FORMAT_DATE -> nullSafe(read, read + ".format(java.time.format.DateTimeFormatter.ofPattern(" + literal(arg) + "))");
            case PARSE_DATE -> nullSafe(read, (targetType == FieldDataType.dateTime ? "java.time.LocalDateTime" : "java.time.LocalDate")
                    + ".parse(String.valueOf(" + read + "), java.time.format.DateTimeFormatter.ofPattern(" + literal(arg) + "))");
            case SCALE -> {
                var scaled = "new java.math.BigDecimal(String.valueOf(" + read + ")).movePointRight(" + Integer.parseInt(arg.strip()) + ")";
                yield nullSafe(read, switch (targetType == null ? FieldDataType.number : targetType) {
                    case integer -> scaled + ".setScale(0, java.math.RoundingMode.HALF_UP).intValueExact()";
                    case string -> scaled + ".toPlainString()";
                    default -> scaled;
                });
            }
            case TEMPLATE -> template(arg);
            case CONSTANT -> constant(arg, targetType);
            case DEFAULT -> "(" + read + " == null" + (isText(sourceField.type()) ? " || " + read + ".isBlank()" : "")
                    + " ? " + constant(arg, targetType) + " : " + read + ")";
            case LOOKUP -> lookup(read, lookupTable(arg), targetType);
            case UPPER -> nullSafe(read, "String.valueOf(" + read + ").toUpperCase(java.util.Locale.ROOT)");
            case LOWER -> nullSafe(read, "String.valueOf(" + read + ").toLowerCase(java.util.Locale.ROOT)");
            case TRIM -> nullSafe(read, "String.valueOf(" + read + ").strip()");
        };
    }

    /** "Reserva {localizador} confirmada" → {@code "Reserva " + source.localizador() + " confirmada"}. */
    static String template(String text) {
        var parts = new ArrayList<String>();
        var m = PLACEHOLDER.matcher(text);
        var last = 0;
        while (m.find()) {
            if (m.start() > last) parts.add(literal(text.substring(last, m.start())));
            parts.add("java.util.Objects.toString(source." + JavaNames.safe(m.group(1)) + "(), \"\")");
            last = m.end();
        }
        if (last < text.length()) parts.add(literal(text.substring(last)));
        return parts.isEmpty() ? "\"\"" : "(" + String.join(" + ", parts) + ")";
    }

    /**
     * "DBL=DBLK; SGL=SNGK" → code → equivalent, in order; {@code *} is the answer for any other code.
     * Null when an entry is not {@code code=value}.
     */
    static java.util.LinkedHashMap<String, String> lookupTable(String argument) {
        var table = new java.util.LinkedHashMap<String, String>();
        if (argument == null) return table;
        for (var entry : argument.split("[;\\n]")) {
            if (entry.isBlank()) continue;
            var eq = entry.indexOf('=');
            if (eq <= 0) return null;
            table.put(entry.substring(0, eq).strip(), entry.substring(eq + 1).strip());
        }
        return table;
    }

    /** A switch over the code; an unknown one fails, naming it, unless the table has {@code *}. */
    static String lookup(String read, java.util.Map<String, String> table, FieldDataType targetType) {
        var cases = new StringBuilder();
        String otherwise = null;
        for (var e : table.entrySet()) {
            if ("*".equals(e.getKey())) { otherwise = constant(e.getValue(), targetType); continue; }
            cases.append("case ").append(literal(e.getKey())).append(" -> ").append(constant(e.getValue(), targetType)).append("; ");
        }
        var fallback = otherwise != null ? otherwise
                : UNKNOWN_CODE + read + ")";
        return nullSafe(read, "switch (String.valueOf(" + read + ")) { " + cases + "default -> " + fallback + "; }");
    }

    /** A constant of the target's type, or null when the text is not one. */
    static String constant(String value, FieldDataType type) {
        if (type == null) type = FieldDataType.string;
        try {
            return switch (type) {
                case integer -> String.valueOf(Integer.parseInt(value.strip()));
                case number, money -> "new java.math.BigDecimal(\"" + new java.math.BigDecimal(value.strip()).toPlainString() + "\")";
                case bool -> {
                    if (!value.strip().equalsIgnoreCase("true") && !value.strip().equalsIgnoreCase("false")) yield null;
                    yield value.strip().toLowerCase(java.util.Locale.ROOT);
                }
                case date -> "java.time.LocalDate.parse(\"" + java.time.LocalDate.parse(value.strip()) + "\")";
                case dateTime -> "java.time.LocalDateTime.parse(\"" + java.time.LocalDateTime.parse(value.strip()) + "\")";
                default -> literal(value);
            };
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A Java string literal of {@code s}. */
    static String literal(String s) {
        var sb = new StringBuilder("\"");
        for (var c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }

    private static String nullSafe(String read, String expr) {
        return "(" + read + " == null ? null : " + expr + ")";
    }

    private static boolean isDate(FieldDataType t) {
        return t == FieldDataType.date || t == FieldDataType.dateTime;
    }

    private static boolean isNumber(FieldDataType t) {
        return t == FieldDataType.integer || t == FieldDataType.number || t == FieldDataType.money;
    }

    private static boolean isText(FieldDataType t) {
        return t == null || t == FieldDataType.string;
    }
}
