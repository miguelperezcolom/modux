package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * Several changes that are one thing for the business: the row of an order, those of its lines and
 * the one of its payment become a single event. It keeps what arrives, by key, until it is complete,
 * and then publishes the event once. What it joins are tables of somebody else whose changes are
 * captured (CDC), events, or both.
 */
public record EventAggregationEntity(
        String id,
        String name,
        String description,
        /** The context that joins them and publishes the event. */
        String boundedContextId,
        List<EventAggregationSourceEntity> sources,
        /**
         * When it is complete, in terms of its sources: {@code pedido.estado == 'CONFIRMADO' and
         * lineas.size() == pedido.num_lineas}. Without it, when there is something of every source
         * that is not optional.
         */
        String completeWhen,
        /** Complete, it still waits for this long without changes: for when nothing says how many are to come. */
        Integer quietSeconds,
        /** How long it is waited for since its first change. */
        Integer timeoutSeconds,
        /** What is done when the time is up; by default it goes on waiting, and says so in the log. */
        OnTimeout onTimeout,
        /** What is published when it is complete. */
        String integrationEventId,
        /** Where each field of the event comes from, when it is not the column of the same name. */
        List<EventAggregationValueEntity> values,
        /**
         * What is published when something changes afterwards: another event, or the same one again.
         * Without it, later changes are ignored.
         */
        String changedEventId,
        /** Publish too what was already complete in the tables the first time they are read. */
        boolean includeExisting,
        String projectId
) implements Identifiable {

    public enum OnTimeout { WAIT, PUBLISH, DISCARD }
}
