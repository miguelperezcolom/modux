package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.subscription.vo.SubscriptionActionType;

public record SubscriptionActionEntity(
        String id,
        String name,
        SubscriptionActionType type,
        String useCaseId,
        String sagaId,
        String projectionId,
        String modelMappingId,
        /**
         * KeepAggregate: the aggregate that is taken over from the system that sends this. While it is kept
         * there, here there is a copy nobody can change; it is found by its first unique key.
         */
        String aggregateId,
        /** KeepAggregate: who may look at how it goes and decide where it is kept. */
        java.util.List<String> roles
) {

    /** Backward-compatible constructor (pre-KeepAggregate callers and stores). */
    public SubscriptionActionEntity(String id, String name, SubscriptionActionType type, String useCaseId,
                                    String sagaId, String projectionId, String modelMappingId) {
        this(id, name, type, useCaseId, sagaId, projectionId, modelMappingId, null, null);
    }

}
