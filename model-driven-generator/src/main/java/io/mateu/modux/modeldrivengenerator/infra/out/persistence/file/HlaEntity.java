package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * A high-level design: how the system answers one or more functional analyses, told over the views
 * already drawn. It generates no code; {@code mvn modux:hla} writes a document for each one.
 */
@lombok.Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record HlaEntity(
        String id,
        String name,
        /** The design in a few lines, for who reads nothing else. */
        String summary,
        /** What it answers. */
        List<String> analysisIds,
        /** In the order they are to be read. */
        List<HlaViewEntity> views,
        /** The decisions behind it. */
        List<String> decisionIds,
        /** Printable review documents. The default is the architecture review. */
        List<ReviewProfile> reviewProfiles,
        String acceptance,
        String maintenance,
        String retirement,
        String revision,
        String stakeholders,
        String constraints,
        String baseline,
        String target,
        String gaps,
        String roadmap,
        String risks,
        String governance,
        String runtimeNotes,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {

    public List<String> analysisIds() {
        return analysisIds == null ? List.of() : analysisIds;
    }

    public List<HlaViewEntity> views() {
        return views == null ? List.of() : views;
    }

    public List<String> decisionIds() {
        return decisionIds == null ? List.of() : decisionIds;
    }
}
