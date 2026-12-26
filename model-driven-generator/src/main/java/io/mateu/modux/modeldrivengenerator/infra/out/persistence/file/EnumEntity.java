package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

public record EnumEntity(String id, List<EnumValueEntity> values,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
,
        /** What people call it; without one, its id. */
        String name
) implements Identifiable {

    /** Backward-compatible constructor (pre-name callers and stores). */
    public EnumEntity(String id, List<EnumValueEntity> values, String projectId) {
        this(id, values, projectId, null);
    }
}
