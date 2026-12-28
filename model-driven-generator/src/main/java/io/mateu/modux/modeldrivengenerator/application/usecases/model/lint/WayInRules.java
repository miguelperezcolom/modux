package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A use case that is generated and nobody can get to: it has no screen and no API, and nothing in
 * the model calls it. The system builds and starts, and what was asked for is nowhere to be found.
 */
public final class WayInRules {

    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();

    /** They name a use case and do not call it: who may use it, or what is told about it. */
    private static final Set<String> ONLY_NAME_IT = Set.of("RoleEntity", "FunctionalAnalysisEntity", "RequirementEntity", "HlaEntity",
            "WorkshopEntity", "StoryEntity", "SystemEntity", "DecisionEntity", "ViewEntity", "DiagramEntity", "NoteEntity", "AreaEntity", "ArchimateRelationEntity",
            "InteractionEntity", "BddScenarioEntity");

    private WayInRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var designed = new HashSet<String>();
        var called = new HashSet<String>();
        for (var element : elements) {
            if (!(element instanceof Identifiable identifiable) || ONLY_NAME_IT.contains(element.getClass().getSimpleName())) continue;
            if (element instanceof BoundedContextEntity context && context.useCaseIds() != null) designed.addAll(context.useCaseIds());
            var node = MAPPER.valueToTree(element);
            // that a context has it does not call it
            if (element instanceof BoundedContextEntity && node instanceof com.fasterxml.jackson.databind.node.ObjectNode object) object.remove("useCaseIds");
            var texts = new HashSet<String>();
            texts(node, texts);
            texts.remove(identifiable.id());
            called.addAll(texts);
        }
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof UseCaseEntity useCase) || !designed.contains(useCase.id()) || Boolean.TRUE.equals(useCase.policy())) continue;
            if (called.contains(useCase.id()) || exposed(useCase)) continue;
            findings.add(new LintFinding("use-case-without-way-in", LintSeverity.WARNING, "UseCase", useCase.id(), useCase.name(),
                    "Nobody can get to it: it has no screen and no API, and nothing in the model calls it. Give it a screen (exposedAsUi)"
                            + " or an API (exposedAsRest), or call it from a page, an event, a schedule or a workflow."));
        }
        return findings;
    }

    private static boolean exposed(UseCaseEntity u) {
        return on(u.exposedAsUi()) || on(u.exposedAsRest()) || on(u.exposedAsGrpc()) || on(u.exposedAsSoap()) || on(u.exposedAsMcp())
                || on(u.exposedAsAsync()) || (u.rowActionForAggregateId() != null && !u.rowActionForAggregateId().isBlank());
    }

    private static boolean on(Boolean value) {
        return Boolean.TRUE.equals(value);
    }

    private static void texts(JsonNode node, Set<String> into) {
        if (node.isTextual()) into.add(node.asText());
        node.forEach(child -> texts(child, into));
    }
}
