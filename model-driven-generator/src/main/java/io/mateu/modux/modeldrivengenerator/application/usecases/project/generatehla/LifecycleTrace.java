package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.CatalogReflection;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelSnapshot;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.RequirementState;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DecisionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.HlaEntity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** A revision-scoped index, independent of the display locale. Never infer deployment or sign-off from a test. */
final class LifecycleTrace {
    private LifecycleTrace() {}

    record Scenario(String key, ScenarioOutcome outcome) {}
    record Resolver(String id, boolean exists, boolean inDesign, List<String> views) {}
    record Requirement(String id, String code, List<String> analysisIds, RequirementState state,
                       boolean criterionRecorded, boolean evidenceRecorded, List<Resolver> resolvers,
                       List<Scenario> scenarios) {}
    record Decision(String id, String status) {}
    record Gap(String kind, String subject) {}
    record Report(String schema, String designId, String revision, List<String> analysisIds,
                  List<Decision> decisions, List<String> serviceIds, List<Requirement> requirements,
                  List<Gap> gaps) {}

    static String json(Traceability trace, ModelSnapshot model, HlaEntity design, HlaScope scope) throws IOException {
        var gaps = new ArrayList<Gap>();
        if (blank(design.revision())) gaps.add(new Gap("NO_REVISION", design.id()));
        if (blank(design.acceptance())) gaps.add(new Gap("NO_ACCEPTANCE_RECORD", design.id()));
        if (blank(design.maintenance())) gaps.add(new Gap("NO_MAINTENANCE_PLAN", design.id()));
        if (blank(design.retirement())) gaps.add(new Gap("NO_RETIREMENT_PLAN", design.id()));
        if (design.views().isEmpty()) gaps.add(new Gap("NO_VIEW", design.id()));
        for (var file : scope.missing) gaps.add(new Gap("MISSING_VIEW", file));

        // Index nested resolvers once. A view of an aggregate also shows its invariants.
        var views = new HashMap<String, Set<String>>();
        scope.views.forEach((file, view) -> {
            for (var member : view.memberIds()) {
                views.computeIfAbsent(member, k -> new TreeSet<>()).add(file);
                var element = trace.element(member);
                if (element != null) {
                    for (var id : CatalogReflection.ids(element)) {
                        views.computeIfAbsent(id, k -> new TreeSet<>()).add(file);
                    }
                }
            }
        });

        var decisions = new ArrayList<Decision>();
        for (var id : design.decisionIds().stream().distinct().sorted().toList()) {
            if (trace.element(id) instanceof DecisionEntity d) {
                decisions.add(new Decision(id, trace.decisions().status(d) == null ? null : trace.decisions().status(d).name()));
            } else gaps.add(new Gap("MISSING_DECISION", id));
        }

        var owners = new TreeMap<String, Set<String>>();
        var analyses = design.analysisIds().stream().distinct().sorted().toList();
        if (analyses.isEmpty()) gaps.add(new Gap("NO_ANALYSIS", design.id()));
        for (var id : analyses) {
            if (!(trace.element(id) instanceof FunctionalAnalysisEntity a)) {
                gaps.add(new Gap("MISSING_ANALYSIS", id));
                continue;
            }
            if (a.requirementIds().isEmpty()) gaps.add(new Gap("NO_REQUIREMENTS", id));
            for (var rid : a.requirementIds()) owners.computeIfAbsent(rid, k -> new TreeSet<>()).add(id);
        }

        var rows = new ArrayList<Requirement>();
        for (var entry : owners.entrySet()) {
            var id = entry.getKey();
            var requirement = trace.requirement(id);
            if (requirement == null) {
                gaps.add(new Gap("MISSING_REQUIREMENT", id));
                continue;
            }
            var links = trace.resolvers(id).stream().sorted()
                    .map(key -> new Resolver(key, trace.has(key), trace.has(key) && scope.shows(key),
                            List.copyOf(views.getOrDefault(key, Set.of())))).toList();
            var scenarios = trace.proofs(id).stream().map(p -> new Scenario(p.key(), p.outcome()))
                    .sorted(Comparator.comparing(Scenario::key)).toList();
            var state = trace.state(requirement);
            if (blank(requirement.criterion())) gaps.add(new Gap("NO_CRITERION", id));
            if (links.isEmpty()) gaps.add(new Gap("NO_RESOLVER", id));
            else if (links.stream().noneMatch(Resolver::inDesign)) gaps.add(new Gap("NOT_IN_DESIGN", id));
            if (links.stream().anyMatch(link -> !link.exists())) gaps.add(new Gap("MISSING_RESOLVER", id));
            if (scenarios.isEmpty() && blank(requirement.evidence())) gaps.add(new Gap("NO_PROOF", id));
            for (var scenario : scenarios) {
                if (scenario.outcome() != ScenarioOutcome.PASSES) {
                    gaps.add(new Gap("SCENARIO_" + scenario.outcome().name(), id + ":" + scenario.key()));
                }
            }
            rows.add(new Requirement(id, requirement.code(), List.copyOf(entry.getValue()), state,
                    !blank(requirement.criterion()), !blank(requirement.evidence()), links, scenarios));
        }
        var services = scope.of(model).services().stream().map(s -> s.id()).distinct().sorted().toList();
        var report = new Report("modux.lifecycle/v1", design.id(), design.revision(), analyses, decisions,
                services, rows, gaps);
        return new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(report) + "\n";
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
