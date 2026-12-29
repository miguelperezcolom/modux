package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.integrationevent.vo.IntegrationEventCompressionType;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.integrationevent.vo.IntegrationEventSerializationFormat;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

public record IntegrationEventEntity(
        String id,
        String name,
        String boundedContextId,
        String description,
        String sourceDomainEventId,
        String payloadModelId,
        String topicName,
        Integer partitions,
        Long retentionMs,
        IntegrationEventSerializationFormat serializationFormat,
        IntegrationEventCompressionType compressionType,
        boolean deadLetterQueueEnabled,
        String deadLetterQueueName,
        Integer maxDeliveryAttempts,
        String schemaVersion,
        String routingKeyField,
        boolean replayable
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** FUTURE: planned, not there yet, nothing is generated for it. DEPRECATED: on its way out, generated and marked. */
        ElementState state,
        /** The day it stops being published (ISO date). It is on its way out from the moment it has one. */
        String sunsetDate
) implements Identifiable {

    /** Backward-compatible constructor (pre-state callers). */
    public IntegrationEventEntity(String id, String name, String boundedContextId, String description, String sourceDomainEventId,
            String payloadModelId, String topicName, Integer partitions, Long retentionMs,
            IntegrationEventSerializationFormat serializationFormat,
            IntegrationEventCompressionType compressionType, boolean deadLetterQueueEnabled,
            String deadLetterQueueName, Integer maxDeliveryAttempts, String schemaVersion,
            String routingKeyField, boolean replayable, String projectId) {
        this(id, name, boundedContextId, description, sourceDomainEventId, payloadModelId, topicName,
                partitions, retentionMs, serializationFormat, compressionType, deadLetterQueueEnabled,
                deadLetterQueueName, maxDeliveryAttempts, schemaVersion, routingKeyField, replayable,
                projectId, null, null);
    }
}
