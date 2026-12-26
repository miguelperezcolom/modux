package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

/** Where a field of the event comes from: {@code pedido.cliente_id}, {@code #sum(lineas, 'importe')}. */
public record EventAggregationValueEntity(
        String id,
        /** The field of the event, by its name. */
        String field,
        String value
) implements Identifiable {
}
