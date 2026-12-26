package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.HlaScope;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.HlaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * An HLA against what it has to answer: a view that is no longer there, and a requirement of its
 * analysis that is resolved by something none of the HLAs of that analysis shows. Warnings.
 */
final class HlaRules {

    private HlaRules() {
    }

    /** {@code projectFolder}: where views are named from; null when the model is not in files, and nothing can be said. */
    static List<LintFinding> check(Collection<?> elements, Path projectFolder) {
        var findings = new ArrayList<LintFinding>();
        var hlas = elements.stream().filter(HlaEntity.class::isInstance).map(HlaEntity.class::cast).toList();
        if (hlas.isEmpty() || projectFolder == null) return findings;
        var scopes = new java.util.HashMap<String, HlaScope>();
        for (var hla : hlas) {
            var scope = new HlaScope(hla, elements, projectFolder);
            scopes.put(hla.id(), scope);
            for (var file : scope.missing) {
                findings.add(new LintFinding("hla-view-missing", LintSeverity.WARNING, "HlaEntity", hla.id(), hla.name(),
                        "There is no view '" + file + "': say its file from the folder of the project (views/name.modux-view.yaml)."));
            }
        }
        var resolvers = RequirementRules.resolvers(elements);
        for (var element : elements) {
            if (!(element instanceof FunctionalAnalysisEntity analysis)) continue;
            var answering = hlas.stream().filter(h -> h.analysisIds().contains(analysis.id())).toList();
            // with a view missing it is not known what it shows; and one nothing resolves is told already
            if (answering.isEmpty() || answering.stream().anyMatch(h -> !scopes.get(h.id()).missing.isEmpty())) continue;
            for (var id : analysis.requirementIds()) {
                var by = resolvers.getOrDefault(id, Set.of());
                if (by.isEmpty() || by.stream().anyMatch(x -> answering.stream().anyMatch(h -> scopes.get(h.id()).shows(x)))) continue;
                var requirement = elements.stream().filter(e -> e instanceof RequirementEntity r && r.id().equals(id)).map(RequirementEntity.class::cast).findFirst();
                requirement.ifPresent(r -> findings.add(new LintFinding("requirement-not-in-hla", LintSeverity.WARNING, "RequirementEntity", r.id(), r.name(),
                        "The HLA of '" + analysis.name() + "' does not explain it: show in one of its views what resolves it, or add the decision that does.")));
            }
        }
        return findings;
    }
}
