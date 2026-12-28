package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * A domain story: how somebody does their work, told sentence by sentence. It generates no code. Each
 * note and each sentence that becomes an element keeps pointing at it.
 */
@lombok.Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record StoryEntity(
        String id,
        String name,
        String description,
        /** Where what it becomes goes. */
        String boundedContextId,
        /** Who and what the story talks about, each one once. */
        List<SketchNoteEntity> notes,
        /** In the order it is told: the number of a sentence is its place. */
        List<StorySentenceEntity> sentences,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {

    public List<SketchNoteEntity> notes() {
        return notes == null ? List.of() : notes;
    }

    public List<StorySentenceEntity> sentences() {
        return sentences == null ? List.of() : sentences;
    }
}
