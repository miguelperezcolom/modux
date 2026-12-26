package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

/**
 * Where contents are kept, by name («documents», «videos»). What stands behind it — a provider's
 * bucket or a store installed with the system — is each environment's business
 * ({@link ContentStoreBindingEntity}), so the same model works on any of them.
 */
public record ContentStoreEntity(
        String id,
        String name,
        /** Free-text description — shown on hover in the editor. */
        String description,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {
}
