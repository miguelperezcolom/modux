package ${project.packageName}.${module.slug}.infra.in.aggregation;

import ${project.packageName}.${module.slug}.application.mappers.Payloads;
<#list events as e>
import ${e.package}.${e.className};
import ${e.package}.${e.className}Publisher;
</#list>
<#if waits>
import ${project.packageName}.${module.slug}.infra.in.arrival.Arrivals;
</#if>
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.scheduling.annotation.Scheduled;

<#if mappers?has_content>
import java.util.LinkedHashMap;
</#if>
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * ${aggregation.name}: ${sources?map(s -> s.what)?join(", ")} become one ${events[0].className}.
 */
@Configuration
@RequiredArgsConstructor
public class ${className} implements Aggregations.Publication {

    static final Aggregations.Definition DEFINITION = new Aggregations.Definition(${literal(aggregation.name)}, List.of(
<#list sources as s>
            new Aggregations.Source(${literal(s.name)}, ${s.many?c}, ${s.required?c})<#sep>,</#sep>
</#list>),
            ${completeWhen}, ${(aggregation.quietSeconds?c)!"null"}, ${(aggregation.timeoutSeconds?c)!"null"}, "${aggregation.onTimeout!"WAIT"}",
            ${(aggregation.includeExisting!false)?c}, ${(laterEvent??)?c}, ${laterComplete?c});

    final Aggregations aggregations;
<#if waits>
    final Arrivals arrivals;
</#if>
<#list mappers as m>
    final ${m.mapperType} ${m.var};
</#list>
<#list events as e>
    final ${e.className}Publisher ${e.var}Publisher;
</#list>
<#if avro>
    /** Avro or JSON on the wire: the payload as JSON either way. */
    final ${project.packageName}.${module.slug}.infra.avro.EventPayloads eventPayloads;
</#if>
<#list sources as s>

    /** ${s.what?cap_first}. */
    @Bean
    public Consumer<Message<<#if avro && !s.table>byte[]<#else>String</#if>>> ${s.function}() {
        return message -> {
            var row = aggregations.read(<#if avro && !s.table>eventPayloads.json(message.getPayload())<#else>message.getPayload()</#if>);
            var key = Payloads.text(Payloads.get(row, ${literal(s.keyField)}));
<#if s.table>
            var id = Payloads.text(Payloads.get(row, ${literal(s.idField)}));
            if (id == null) throw new IllegalArgumentException(${literal(s.what + " has no column " + s.idField + " to tell its rows apart")});
            var deleted = "true".equals(String.valueOf(row.remove("__deleted")));
            // «r»: it was already there the first time the table was read
            var live = !"r".equals(row.remove("__op"));
            row.keySet().removeIf(k -> k.startsWith("__"));
            aggregations.changed(DEFINITION, ${literal(s.name)}, id, key, deleted ? null : row, live, this);
<#else>
            if (key == null) throw new IllegalArgumentException(${literal(s.what + " came without " + s.keyField)});
<#if s.idField?has_content>
            var id = Payloads.text(Payloads.get(row, ${literal(s.idField)}));
            if (id == null) throw new IllegalArgumentException(${literal(s.what + " came without " + s.idField)});
<#elseif s.many>
            // the same message twice is the same one
            var id = message.getHeaders().get("kafka_receivedTopic") + "-" + message.getHeaders().get("kafka_receivedPartitionId") + "-" + message.getHeaders().get("kafka_offset");
<#else>
            var id = key;
</#if>
            aggregations.changed(DEFINITION, ${literal(s.name)}, id, key, row, true, this);
</#if>
        };
    }
</#list>
<#if waits>

    @Scheduled(fixedDelayString = "${r"${modux.aggregation.check-ms:1000}"}")
    void onTime() {
        aggregations.onTime(DEFINITION, until -> arrivals.readUntil(until, <#list sources as s>"${s.function}"<#sep>, </#sep></#list>), this);
    }
</#if>
<#macro fields e><#list e.fields as f>
                ${f.expr}<#sep>,</#sep>
</#list></#macro>

    @Override
    public Object event(Map<String, Object> <#if mappers?has_content>arrived<#else>joined</#if>, boolean later) {
<#if mappers?has_content>
        var joined = new LinkedHashMap<String, Object>(arrived);
<#list sources?filter(s -> s.translate??) as s>
<#if s.many>
        joined.computeIfPresent(${literal(s.name)}, (name, rows) -> ((List<?>) rows).stream().map(row -> ${s.translate?replace("$", "row")}).toList());
<#else>
        joined.computeIfPresent(${literal(s.name)}, (name, row) -> ${s.translate?replace("$", "row")});
</#if>
</#list>
</#if>
<#if laterEvent?? && laterEvent.className != events[0].className>
        if (later) return new ${laterEvent.className}(
<@fields laterEvent/>
        );
</#if>
        return new ${events[0].className}(
<@fields events[0]/>
        );
    }

    @Override
    public void publish(Object event) {
<#list events as e>
        if (event instanceof ${e.className} e) ${e.var}Publisher.publish(e);
</#list>
    }
}
