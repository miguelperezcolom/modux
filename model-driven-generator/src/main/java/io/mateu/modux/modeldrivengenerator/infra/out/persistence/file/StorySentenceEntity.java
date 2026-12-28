package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/** Who does what, with what: a sketch until it says which use case it became. */
@lombok.Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record StorySentenceEntity(
        String id,
        /** Who does it: a note of this story. */
        String actorNoteId,
        /** What they do, as it is told. */
        String activity,
        /** With what: a note of this story. */
        String objectNoteId,
        /** How the sentence goes on: to whom, with what else. */
        List<StoryStepEntity> then,
        /** The use case it became, or that was already there. */
        String elementId
) {
    public List<StoryStepEntity> then() {
        return then == null ? List.of() : then;
    }

    public boolean sketch() {
        return elementId == null || elementId.isBlank();
    }
}
