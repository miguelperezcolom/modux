package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A note of a workshop: a sketch until it says which element it became. */
@lombok.Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record SketchNoteEntity(
        String id,
        /** What it is about. */
        SketchKind kind,
        /** As it was written. Once it is an element, that one's name is what is shown. */
        String text,
        /** The element it became, or that was already there. */
        String elementId,
        /** It happens at the same moment as the note before it: they share a place in the timeline of a workshop. */
        Boolean together
) {
    public boolean sketch() {
        return elementId == null || elementId.isBlank();
    }
}
