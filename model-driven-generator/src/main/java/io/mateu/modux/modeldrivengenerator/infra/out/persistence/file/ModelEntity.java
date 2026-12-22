package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

public record ModelEntity(
        String id,
        String name,
        List<ModelFieldEntity> fields,
        List<ModelValidationEntity> validations
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /**
         * Shared field sets (X-04): models whose fields this one has too, in order, before its own —
         * audit fields, a scope, the columns every code table has. Merged when the model is generated;
         * a field of its own with the same name wins. A mixin may have mixins of its own.
         */
        List<String> mixinModelIds
) implements Identifiable {

    /** Backward-compatible constructor (pre-mixins callers and stores). */
    public ModelEntity(String id, String name, List<ModelFieldEntity> fields,
                       List<ModelValidationEntity> validations, String projectId) {
        this(id, name, fields, validations, projectId, null);
    }

    /** The mixins, never null. */
    public List<String> mixinModelIds() {
        return mixinModelIds != null ? mixinModelIds : List.of();
    }
}
