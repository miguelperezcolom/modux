package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * A workshop: notes about what happens, in order, before knowing what they are in the model. It
 * generates no code. Each note that becomes an element keeps pointing at it.
 */
@lombok.Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record WorkshopEntity(
        String id,
        String name,
        String description,
        /** Where what its notes become goes. */
        String boundedContextId,
        /** In the order things happen. */
        List<SketchNoteEntity> notes,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {

    public List<SketchNoteEntity> notes() {
        return notes == null ? List.of() : notes;
    }
}
