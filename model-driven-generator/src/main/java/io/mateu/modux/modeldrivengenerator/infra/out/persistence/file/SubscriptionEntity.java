package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

@lombok.Builder(toBuilder = true)
public record SubscriptionEntity(
        String id,
        String name,
        String eventName,
        String sourceService,
        String inputModelId,
        String topicName,
        String consumerGroup,
        Integer retryCount,
        String deadLetterTopic,
        List<SubscriptionActionEntity> actions,
        String scalingStrategy,
        String filterExpression,
        Integer batchSize,
        Long batchTimeout,
        String offsetResetStrategy,
        Long consumerTimeout,
        boolean idempotencyEnabled,
        String idempotencyKeyField
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** Free-text description — shown on hover in the editor, edited in the ficha. */
        String description,
        /**
         * Instead of a topic: a table of somebody else whose changes are captured. Each change is a message
         * with the row; a field of its model with {@code systemValue} CHANGE_KIND says what happened to it.
         */
        String externalTableId,
        /** With a table: what was already in it the first time it is read is told too. */
        boolean includeExisting,
        /** In what order they are done, when it matters. */
        SubscriptionOrderingEntity ordering
) implements Identifiable {

    /** Backward-compatible constructor (pre-table and pre-ordering callers and stores). */
    public SubscriptionEntity(String id, String name, String eventName, String sourceService,
            String inputModelId, String topicName, String consumerGroup, Integer retryCount,
            String deadLetterTopic, List<SubscriptionActionEntity> actions, String scalingStrategy,
            String filterExpression, Integer batchSize, Long batchTimeout, String offsetResetStrategy,
            Long consumerTimeout, boolean idempotencyEnabled, String idempotencyKeyField,
            String projectId, String description) {
        this(id, name, eventName, sourceService, inputModelId, topicName, consumerGroup, retryCount,
                deadLetterTopic, actions, scalingStrategy, filterExpression, batchSize, batchTimeout,
                offsetResetStrategy, consumerTimeout, idempotencyEnabled, idempotencyKeyField,
                projectId, description, null, false, null);
    }

    /** Backward-compatible constructor (pre-description callers). */
    public SubscriptionEntity(String id, String name, String eventName, String sourceService,
            String inputModelId, String topicName, String consumerGroup, Integer retryCount,
            String deadLetterTopic, List<SubscriptionActionEntity> actions, String scalingStrategy,
            String filterExpression, Integer batchSize, Long batchTimeout, String offsetResetStrategy,
            Long consumerTimeout, boolean idempotencyEnabled, String idempotencyKeyField,
            String projectId) {
        this(id, name, eventName, sourceService, inputModelId, topicName, consumerGroup, retryCount,
                deadLetterTopic, actions, scalingStrategy, filterExpression, batchSize, batchTimeout,
                offsetResetStrategy, consumerTimeout, idempotencyEnabled, idempotencyKeyField,
                projectId, null);
    }
}
