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
 * ${javaComment(aggregation.name)}: ${javaComment(sources?map(s -> s.what)?join(", "))} become one ${events[0].className}.
<#if busIdentity!false>
 *
 * <p>What a service of this system sends is joined only when its signature holds (MessageIdentity);
 * what comes from outside the system (a table's change feed, an external system's event) carries no
 * signature and is joined as such. An event joined from any of those is published under the name
 * {@value #EXTERNAL_INPUT}, so its signature says that part of it came from outside; joined again
 * into another event, it keeps that name.
</#if>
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
<#if busIdentity!false>
    final org.springframework.core.env.Environment env;

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(${className}.class);
    /** Marks a row that came without a signature, from outside the system. */
    static final String UNSIGNED = "__modux_unsigned";
    /** Who a combined event is published as when part of it came from outside the system. */
    static final String EXTERNAL_INPUT = "external-input";
    /** Whether the event just built holds something from outside (read when it is published). */
    private static final ThreadLocal<Boolean> FROM_OUTSIDE = ThreadLocal.withInitial(() -> false);
</#if>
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
<#if busIdentity!false>
        var identities = new ${project.packageName}.${module.slug}.infra.in.async.MessageIdentity(env);
</#if>
        return message -> {
<#if busIdentity!false>
            var signed = identities.verify(message);
<#if s.external!false>
            // ${javaComment(s.what)} comes from outside the system: it carries no signature
            if (signed == null) {
                log.warn("${jstr(className)}: joined an unsigned message from outside the system ({})", ${literal(s.name)});
            }
<#else>
            if (signed == null) {
                // not put on the bus by a service of this system (no valid signature): never joined
                log.error("${jstr(className)}: refused a message without a valid identity (topic {})",
                        message.getHeaders().get("kafka_receivedTopic"));
                // with a cause, so the binder can put it aside in the dead-letter topic; never retried (a bad signature never turns good)
                throw new org.springframework.messaging.MessagingException(message, "message without a valid identity",
                        new SecurityException("message without a valid identity"));
            }
</#if>
</#if>
            var row = aggregations.read(<#if avro && !s.table>eventPayloads.json(message.getPayload())<#else>message.getPayload()</#if>);
            var key = Payloads.text(Payloads.get(row, ${literal(s.keyField)}));
<#if s.table>
            var id = Payloads.text(Payloads.get(row, ${literal(s.idField)}));
            if (id == null) throw new IllegalArgumentException(${literal(s.what + " has no column " + s.idField + " to tell its rows apart")});
            var deleted = "true".equals(String.valueOf(row.remove("__deleted")));
            // «r»: it was already there the first time the table was read
            var live = !"r".equals(row.remove("__op"));
            row.keySet().removeIf(k -> k.startsWith("__"));
<#if busIdentity!false && s.external!false>
            if (signed == null) {
                row.put(UNSIGNED, true);
            }
</#if>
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
<#if busIdentity!false>
            row.remove(UNSIGNED);
            // an event that was itself built with something from outside keeps saying so
<#if s.external!false>
            if (signed == null || EXTERNAL_INPUT.equals(signed.name())) {
<#else>
            if (EXTERNAL_INPUT.equals(signed.name())) {
</#if>
                row.put(UNSIGNED, true);
            }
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
<#if busIdentity!false>
    public Object event(Map<String, Object> marked, boolean later) {
        FROM_OUTSIDE.set(unsigned(marked));
        var <#if mappers?has_content>arrived<#else>joined</#if> = withoutMarks(marked);
<#else>
    public Object event(Map<String, Object> <#if mappers?has_content>arrived<#else>joined</#if>, boolean later) {
</#if>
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
<#if busIdentity!false>
        if (FROM_OUTSIDE.get()) {
            // part of it came from outside the system: the signature says so
            var previous = org.springframework.security.core.context.SecurityContextHolder.getContext();
            var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
            context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                    .authenticated(EXTERNAL_INPUT, null, List.of()));
            org.springframework.security.core.context.SecurityContextHolder.setContext(context);
            try {
                send(event);
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.setContext(previous);
            }
            return;
        }
        send(event);
    }

    private void send(Object event) {
</#if>
<#list events as e>
        if (event instanceof ${e.className} e) {
            ${e.var}Publisher.publish(e);
        }
</#list>
    }
<#if busIdentity!false>

    /** Whether a row of what was joined came without a signature. */
    @SuppressWarnings("unchecked")
    static boolean unsigned(Map<String, Object> joined) {
        for (var value : joined.values()) {
            if (value instanceof Map<?, ?> row && Boolean.TRUE.equals(row.get(UNSIGNED))) {
                return true;
            }
            if (value instanceof List<?> rows && rows.stream().anyMatch(r -> r instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get(UNSIGNED)))) {
                return true;
            }
        }
        return false;
    }

    /** What was joined, without the marks: they are not data of the event. */
    static Map<String, Object> withoutMarks(Map<String, Object> joined) {
        var clean = new java.util.LinkedHashMap<String, Object>();
        joined.forEach((name, value) -> {
            if (value instanceof Map<?, ?> row) {
                var copy = new java.util.LinkedHashMap<Object, Object>(row);
                copy.remove(UNSIGNED);
                clean.put(name, copy);
            } else if (value instanceof List<?> rows) {
                clean.put(name, rows.stream().map(r -> {
                    if (r instanceof Map<?, ?> m) {
                        var copy = new java.util.LinkedHashMap<Object, Object>(m);
                        copy.remove(UNSIGNED);
                        return copy;
                    }
                    return r;
                }).toList());
            } else {
                clean.put(name, value);
            }
        });
        return clean;
    }
</#if>
}
