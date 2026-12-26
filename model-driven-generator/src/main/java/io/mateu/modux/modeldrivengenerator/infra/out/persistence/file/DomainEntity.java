package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.DnsProviderType;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * A domain the system lives in (acme.com). The addresses of the environments belong to it by their
 * ending, and {@code modux:deploy} points them; {@code records} are the rest. Modux is a guest in
 * it: {@code modux:dns} adds these records and changes only what modux created.
 */
public record DomainEntity(
        String id,
        /** The domain itself: acme.com. */
        String name,
        /** Free-text description — shown on hover in the editor. */
        String description,
        /** Who serves its DNS (token from the environment, never here); null = somebody creates its records by hand. */
        DnsProviderType provider,
        List<DnsRecordEntity> records,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {

    public List<DnsRecordEntity> records() {
        return records != null ? records : List.of();
    }
}
