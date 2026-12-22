package ${project.packageName}.${module.slug}.infra.in.projection;

import com.fasterxml.jackson.databind.ObjectMapper;
import ${project.packageName}.${module.slug}.infra.out.persistence.${readModel.entityClassName};
import ${project.packageName}.${module.slug}.infra.out.persistence.${readModel.className}EntityRepository;
import java.util.Map;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

/**
 * The ${readModel.name} read model follows the ${poll.source} table of ${poll.system}: every change of a row, captured from
 * the log of its database (Debezium, topic {@code ${poll.topic}}), is applied by its {@code id}; the first
 * time, the rows that were already there. Columns match the read model's fields by name, ignoring case
 * and underscores ({@code precio_unitario} is {@code precioUnitario}). A change that arrives twice changes nothing.
 */
@Configuration
@RequiredArgsConstructor
public class ${className} {

    final ${readModel.className}EntityRepository repository;
    final ObjectMapper mapper;

    @Bean
    public Consumer<Message<String>> ${className?uncap_first}Changes() {
        return message -> {
            try {
                @SuppressWarnings("unchecked")
                var row = (Map<String, Object>) mapper.readValue(message.getPayload(), Map.class);
                apply(row);
            } catch (Exception e) {
                // thrown on: it is tried again, and then kept apart in ${poll.topic}.dlq.*: never skipped in silence
                throw new IllegalStateException("${className}: a change of ${poll.source} could not be applied", e);
            }
        };
    }

    void apply(Map<String, Object> row) {
        var key = value(row, "id");
        if (key == null) throw new IllegalArgumentException("${poll.source} has no id column to tell its rows apart");
        var id = String.valueOf(key);
        if ("true".equals(String.valueOf(row.get("__deleted")))) {
            repository.findById(id).ifPresent(repository::delete);
            return;
        }
        var entity = repository.findById(id).orElseGet(${readModel.entityClassName}::new);
        entity.setId(id);
<#list fields as f>
<#if f.name != "id">
<#assign v = 'value(row, "' + f.name + '")'>
<#if !f.basicType>
        entity.set${f.name?cap_first}Id(text(${v}));
<#elseif f.type == "integer">
        entity.set${f.name?cap_first}(${v} == null ? null : new java.math.BigDecimal(text(${v})).intValue());
<#elseif f.type == "number" || f.type == "money">
        entity.set${f.name?cap_first}(${v} == null ? null : new java.math.BigDecimal(text(${v})));
<#elseif f.type == "bool">
        entity.set${f.name?cap_first}(${v} == null ? null : ${v} instanceof Number n ? n.intValue() != 0 : Boolean.valueOf(text(${v})));
<#elseif f.type == "date">
        entity.set${f.name?cap_first}(${v} == null ? null : dateTime(${v}, true).toLocalDate());
<#elseif f.type == "dateTime">
        entity.set${f.name?cap_first}(${v} == null ? null : dateTime(${v}, false));
<#elseif f.type == "time">
        entity.set${f.name?cap_first}(${v} == null ? null : ${v} instanceof Number n ? java.time.LocalTime.ofNanoOfDay(n.longValue() * 1_000_000)
                : java.time.LocalTime.parse(text(${v}).replaceAll("(Z|[+-]\\d\\d:\\d\\d)$", "")));
<#else>
        entity.set${f.name?cap_first}(text(${v}));
</#if>
</#if>
</#list>
        repository.save(entity);
    }
<#if fields?filter(f -> f.name != "id" && f.basicType && (f.type == "date" || f.type == "dateTime"))?has_content>

    /** A day comes as days since 1970, a moment as milliseconds; one with a time zone, as text. */
    private static java.time.LocalDateTime dateTime(Object value, boolean day) {
        if (value instanceof Number n) {
            // more days than any date has: the column was a moment, and the field keeps its day
            return day && Math.abs(n.longValue()) < 5_000_000 ? java.time.LocalDate.ofEpochDay(n.longValue()).atStartOfDay()
                    : java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(n.longValue()), java.time.ZoneOffset.UTC);
        }
        var text = String.valueOf(value).replace(' ', 'T');
        return text.length() == 10 ? java.time.LocalDate.parse(text).atStartOfDay()
                : text.matches(".*(Z|[+-]\\d\\d:\\d\\d)$") ? java.time.OffsetDateTime.parse(text).atZoneSameInstant(java.time.ZoneOffset.UTC).toLocalDateTime()
                : java.time.LocalDateTime.parse(text);
    }
</#if>

    /** The row's value for a field: same name ignoring case and underscores. */
    private static Object value(Map<String, Object> row, String field) {
        var wanted = field.replace("_", "").toLowerCase();
        for (var e : row.entrySet()) {
            if (e.getKey() != null && e.getKey().replace("_", "").toLowerCase().equals(wanted)) return e.getValue();
        }
        return null;
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
