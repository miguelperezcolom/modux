package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

/** One of the things an aggregation joins: a captured table of somebody else, or an event. */
public record EventAggregationSourceEntity(
        String id,
        /** How conditions and values call it: {@code pedido}, {@code lineas}. */
        String name,
        String externalTableId,
        /** An integration event, or a domain event published as one. */
        String eventId,
        /** The column or field that says which group it belongs to: {@code pedido_id}. */
        String keyField,
        /** What tells one from another; {@code id} in a table. An event without it is told by its message. */
        String idField,
        /** Many per key (the lines), as opposed to one (the order). */
        boolean many,
        /** It can be complete without any. */
        boolean optional,
        /**
         * The mapping from what each one is to what the event says: to the model of the event, or to that
         * of the elements of its list when they are many.
         */
        String modelMappingId
) implements Identifiable {
}
