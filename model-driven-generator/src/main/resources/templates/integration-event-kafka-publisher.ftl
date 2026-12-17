package ${project.packageName}.${module.slug}.infra.out.integration;

import ${project.packageName}.${module.slug}.application.out.integration.${className};
import ${project.packageName}.${module.slug}.application.out.integration.${className}Publisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.stream.function.StreamOperations;
import org.springframework.stereotype.Component;

/** Publishes ${className} to its topic (Kafka, via Spring Cloud Stream's dynamic destinations). */
@Component
@RequiredArgsConstructor
public class ${className}KafkaPublisher implements ${className}Publisher {

    static final String TOPIC = "${integrationEvent.topicName!""}";

    final StreamOperations streamBridge;
    final ObjectMapper objectMapper;
<#if avro!false>
    final ${project.packageName}.${module.slug}.infra.avro.EventPayloads eventPayloads;

    /** Its Avro schema (also in avro/${className}.avsc), registered under the topic on first use. */
    static final String SCHEMA = ${avroSchema};

    @Override
    public void publish(${className} event) {
        streamBridge.send(TOPIC, org.springframework.messaging.support.MessageBuilder
                .withPayload(eventPayloads.avro(TOPIC, SCHEMA, event))
                .setHeader("contentType", "application/vnd.apache.avro+binary").build());
    }
<#else>

    @Override
    public void publish(${className} event) {
        try {
            streamBridge.send(TOPIC, objectMapper.writeValueAsString(event));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize ${className}", e);
        }
    }
</#if>
}
