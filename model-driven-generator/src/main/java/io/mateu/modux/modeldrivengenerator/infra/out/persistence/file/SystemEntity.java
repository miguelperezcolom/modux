package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

/**
 * A system of ours as a whole, seen from outside: who uses it, what it uses, and what it is made of
 * (the outer levels of C4). It is drawn and documented; what is generated are the services.
 */
@lombok.Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record SystemEntity(
        String id,
        String name,
        String description,
        /** The system it is a part of; null for the outermost. */
        String parentSystemId,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** FUTURE: planned, not there yet, nothing is generated for it. DEPRECATED: on its way out, generated and marked. */
        ElementState state
) implements Identifiable {
}
