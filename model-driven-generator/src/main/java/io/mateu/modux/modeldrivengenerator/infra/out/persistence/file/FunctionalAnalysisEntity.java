package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * A functional analysis: what is asked for, before and apart from how it is built. It gathers
 * requirements and use cases of the model — the same ones that are designed later, not copies. It
 * generates no code; {@code mvn modux:af} writes its document, with what resolves each requirement.
 */
@lombok.Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record FunctionalAnalysisEntity(
        String id,
        String name,
        /** What it is for: what the business gets out of it. */
        String objective,
        /** What it leaves out, said so that nobody expects it. */
        String outOfScope,
        /** Where it comes from: the document or the page it was taken from. */
        String source,
        /** In the order they are to be read. */
        List<String> requirementIds,
        /** In the order they are to be read. */
        List<String> useCaseIds,
        String description,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {

    public List<String> requirementIds() {
        return requirementIds == null ? List.of() : requirementIds;
    }

    public List<String> useCaseIds() {
        return useCaseIds == null ? List.of() : useCaseIds;
    }
}
