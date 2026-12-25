<#assign lists = ((payloadModel.fields)![])?filter(f -> (f.type!"") == "array" || (f.holds!false))>
package ${project.packageName}.${module.slug}.infra.out.integration;

import ${project.packageName}.${module.slug}.application.out.integration.${className};
import ${project.packageName}.${module.slug}.application.out.integration.${className}Publisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.stream.function.StreamOperations;
import org.springframework.stereotype.Component;

/** Publishes ${javaComment(className)} to its topic (Kafka, via Spring Cloud Stream's dynamic destinations). */
@Component
@RequiredArgsConstructor
public class ${className}KafkaPublisher implements ${className}Publisher {

    static final String TOPIC = "${jstr(integrationEvent.topicName!"")}";

    final StreamOperations streamBridge;
    final ObjectMapper objectMapper;
<#if avro!false>
    final ${project.packageName}.${module.slug}.infra.avro.EventPayloads eventPayloads;

    /** Its Avro schema (also in avro/${javaComment(className)}.avsc), registered under the topic on first use. */
    static final String SCHEMA = ${avroSchema};

    @Override
    public void publish(${className} event) {
        streamBridge.send(TOPIC, org.springframework.messaging.support.MessageBuilder
                .withPayload(eventPayloads.avro(TOPIC, SCHEMA, <#if lists?has_content>said(event)<#else>event</#if>))
                .setHeader("contentType", "application/vnd.apache.avro+binary").build());
    }
<#else>

    @Override
    public void publish(${className} event) {
        try {
            streamBridge.send(TOPIC, objectMapper.writeValueAsString(<#if lists?has_content>said(event)<#else>event</#if>));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize ${jstr(className)}", e);
        }
    }
</#if>
<#if lists?has_content>

    /** The event as it travels: a list, or a model inside, is kept here as JSON text and is sent as what it is. */
    private com.fasterxml.jackson.databind.JsonNode said(${className} event) {
        com.fasterxml.jackson.databind.node.ObjectNode said = objectMapper.valueToTree(event);
        for (var list : java.util.List.of(<#list lists as f>"${f.name}"<#sep>, </#sep></#list>)) {
            if (!said.path(list).isTextual()) continue;
            try {
                var items = objectMapper.readTree(said.path(list).asText());
                if (items.isContainerNode()) said.set(list, items);
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                said.put(list, said.path(list).asText()); // it is not JSON: it goes as it is
            }
        }
        return said;
    }
</#if>
}
