package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * A kind of content the business keeps — a signed contract, a product photo, a training video — with
 * its rules: what is accepted, who sees it and whether it may be shared. A {@code file}
 * field holds one with {@code contentTypeId}; the field then keeps a reference, never the bytes.
 *
 * <p>The model sets the rules and their limits. Who may see ONE given file, and the links to it, are
 * data of the running application, always within these limits.
 */
public record ContentTypeEntity(
        String id,
        String name,
        /** The bounded context it belongs to. */
        String boundedContextId,
        /** Free-text description — shown on hover in the editor. */
        String description,
        /** The content store that keeps it; null = the default store, «contents». */
        String contentStoreId,
        /** What is accepted: media types ({@code application/pdf}, {@code video/*}) or extensions ({@code .pdf}). */
        List<String> accept,
        /** The largest file accepted, in bytes; null = 100 MB. */
        Long maxBytes,
        /** Who sees it, besides reaching the row that holds it; null = whoever reaches the row. */
        ContentAccessEntity access,
        /** Whether and how it can be shared (its own access list, links); null = it cannot. */
        ContentSharingEntity sharing,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {

    public List<String> accept() {
        return accept != null ? accept : List.of();
    }
}
