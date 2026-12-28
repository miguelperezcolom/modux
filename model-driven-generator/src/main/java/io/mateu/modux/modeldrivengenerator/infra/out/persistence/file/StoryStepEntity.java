package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;

/** What follows in a sentence: «to the», librarian. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record StoryStepEntity(
        /** The words in between. */
        String activity,
        /** A note of this story. */
        String noteId
) {
}
