package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ArchimateRelationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What is asked for against what is designed: a requirement nothing resolves, a non-functional one
 * nobody could check, two with the same code. All warnings: an analysis just written has them all.
 */
public final class RequirementRules {

    private RequirementRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        var resolvers = resolvers(elements);
        var codes = new HashMap<String, RequirementEntity>();
        // by id: of two with the same code, it is always the same one that is told
        for (var r : elements.stream().filter(RequirementEntity.class::isInstance).map(RequirementEntity.class::cast)
                .sorted(java.util.Comparator.comparing(RequirementEntity::id)).toList()) {
            if (resolvers.getOrDefault(r.id(), Set.of()).isEmpty()) {
                findings.add(finding("requirement-unresolved", r, "Nothing resolves it: say what does (resolvedByIds), "
                        + "or draw it as realizing it."));
            }
            if (r.nonFunctional() && blank(r.criterion())) {
                findings.add(finding("requirement-without-criterion", r, "It does not say how it is known to be met: "
                        + "give it a criterion with its figures."));
            }
            if (!blank(r.code())) {
                var other = codes.putIfAbsent(r.code().strip().toLowerCase(Locale.ROOT), r);
                if (other != null) {
                    findings.add(finding("requirement-code", r, "Its code, " + r.code() + ", is also that of '" + other.name() + "'."));
                }
            }
        }
        return findings;
    }

    /** What resolves each requirement, by id: what it says, what is drawn as realizing it, and the use cases with a scenario of it. */
    public static Map<String, Set<String>> resolvers(Collection<?> elements) {
        var resolvers = new HashMap<String, Set<String>>();
        for (var element : elements) {
            if (element instanceof RequirementEntity r) resolvers.computeIfAbsent(r.id(), k -> new LinkedHashSet<>()).addAll(r.resolvedByIds());
        }
        for (var element : elements) {
            if (element instanceof ArchimateRelationEntity a && "realization".equalsIgnoreCase(a.type()) && resolvers.containsKey(a.targetId())) {
                resolvers.get(a.targetId()).add(a.sourceId());
            }
            if (element instanceof UseCaseEntity u && u.scenarios() != null) {
                u.scenarios().stream().flatMap(s -> s.requirementIds().stream()).filter(resolvers::containsKey)
                        .forEach(id -> resolvers.get(id).add(u.id()));
            }
        }
        return resolvers;
    }

    /** The use cases an analysis asks for: having no context yet is not a mistake, they are still to be designed. */
    static Set<String> analysed(Collection<?> elements) {
        var ids = new HashSet<String>();
        for (var element : elements) if (element instanceof FunctionalAnalysisEntity a) ids.addAll(a.useCaseIds());
        return ids;
    }

    private static LintFinding finding(String rule, RequirementEntity r, String message) {
        return new LintFinding(rule, LintSeverity.WARNING, "RequirementEntity", r.id(), r.name(), message);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
