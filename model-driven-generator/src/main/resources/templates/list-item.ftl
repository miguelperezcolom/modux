package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * One element of a list the domain keeps as JSON text (the lines of an order): what an operation that
 * goes through the list reads and changes. A value that is not there is null.
 */
public record ListItem(Map<String, Object> values) {

    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    /** The elements of the list, in their order; none when it is empty. */
    public static List<ListItem> of(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return JSON.readValue(json, new TypeReference<List<Map<String, Object>>>() { }).stream().map(ListItem::new).toList();
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Not a list: " + e.getOriginalMessage(), e);
        }
    }

    /**
     * One element received on its own (none when there is not): exactly one JSON object, keeping only
     * the element's fields ({@code "name:type"}) and refusing a value of another type.
     */
    public static List<ListItem> one(String json, String... fields) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        Map<String, Object> values;
        try {
            var node = JSON.readTree(json);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("One element is expected: a JSON object");
            }
            values = JSON.convertValue(node, new TypeReference<Map<String, Object>>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Not an element: " + e.getOriginalMessage(), e);
        }
        if (fields.length == 0) {
            return List.of(new ListItem(values));
        }
        var kept = new java.util.LinkedHashMap<String, Object>();
        for (var field : fields) {
            var colon = field.indexOf(':');
            var name = field.substring(0, colon);
            var type = field.substring(colon + 1);
            if (!values.containsKey(name)) {
                continue;
            }
            var value = values.get(name);
            var fits = value == null || switch (type) {
                case "integer", "number", "money" -> value instanceof Number;
                case "bool" -> value instanceof Boolean;
                case "object", "array", "json" -> true;
                default -> value instanceof String;
            };
            if (!fits) {
                throw new IllegalArgumentException(name + " is not a " + type);
            }
            kept.put(name, value);
        }
        return List.of(new ListItem(kept));
    }

    /** The JSON text of a list, to keep it. */
    public static String json(List<ListItem> items) {
        try {
            return JSON.writeValueAsString(items.stream().map(ListItem::values).toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot write the list", e);
        }
    }

    /** One list after another, as JSON text. */
    public static String join(List<ListItem> first, List<ListItem> second) {
        return json(Stream.concat(first.stream(), second.stream()).toList());
    }

    /** Changes a value of the element. Whoever holds the list keeps the change with {@link #json}. */
    public void set(String field, Object value) {
        values.put(field, switch (value) {
            case null -> null;
            case Number number -> number;
            case Boolean bool -> bool;
            case List<?> items -> items.stream().map(i -> i instanceof ListItem item ? item.values() : i).toList();
            default -> value.toString();
        });
    }

    public String text(String field) {
        var value = values.get(field);
        if (value instanceof Map || value instanceof List) {
            try {
                return JSON.writeValueAsString(value);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Cannot write " + field, e);
            }
        }
        return value == null ? null : value.toString();
    }

    public BigDecimal decimal(String field) {
        var text = written(field);
        return text == null ? null : new BigDecimal(text);
    }

    public Integer integer(String field) {
        var number = decimal(field);
        return number == null ? null : Integer.valueOf(number.intValueExact());
    }

    public Boolean bool(String field) {
        var text = written(field);
        return text == null ? null : Boolean.valueOf(text);
    }

    public LocalDate date(String field) {
        var text = written(field);
        return text == null ? null : LocalDate.parse(text);
    }

    public LocalTime time(String field) {
        var text = written(field);
        return text == null ? null : LocalTime.parse(text);
    }

    public LocalDateTime datetime(String field) {
        var text = written(field);
        return text == null ? null : LocalDateTime.parse(text);
    }

    private String written(String field) {
        var text = text(field);
        return text == null || text.isBlank() ? null : text;
    }
}
