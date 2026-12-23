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

/**
 * One element of a list the domain keeps as JSON text (the lines of an order): what an operation that
 * goes through the list reads. A value that is not there is null.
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
