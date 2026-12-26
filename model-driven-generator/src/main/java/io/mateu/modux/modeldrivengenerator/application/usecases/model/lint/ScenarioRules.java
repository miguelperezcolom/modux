package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EnumEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScenarioFactEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseScenarioEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A scenario is a test to write: it needs an id to find that test again, and to say what happens.
 * What it says about elements of the model has to be true of them: the fields it gives values to
 * exist, and an enumeration has the value. An id that is nowhere is the referential check's.
 */
public final class ScenarioRules {

    private final Map<String, ModelEntity> models = new HashMap<>();
    private final Map<String, EnumEntity> enums = new HashMap<>();
    private final ScenarioElements named;
    private final List<LintFinding> findings = new ArrayList<>();

    private ScenarioRules(Collection<?> elements) {
        named = new ScenarioElements(elements);
        for (var element : elements) {
            if (element instanceof ModelEntity m) models.put(m.id(), m);
            if (element instanceof EnumEntity e) enums.put(e.id(), e);
        }
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var rules = new ScenarioRules(elements);
        for (var element : elements) {
            if (element instanceof UseCaseEntity useCase && useCase.scenarios() != null) rules.check(useCase);
        }
        return rules.findings;
    }

    private void check(UseCaseEntity useCase) {
        var ids = new HashSet<String>();
        for (var scenario : useCase.scenarios()) {
            var name = scenario.name() == null || scenario.name().isBlank() ? scenario.id() : scenario.name();
            if (scenario.id() == null || scenario.id().isBlank() || !ids.add(scenario.id())) {
                add(LintSeverity.ERROR, useCase, "The scenario '" + name + "' needs an id of its own: its test is found by it.");
            }
            if (named.text(useCase, scenario).isBlank()) {
                add(LintSeverity.WARNING, useCase, "The scenario '" + name + "' does not say what happens; no test is generated for it.");
            }
            facts(useCase, scenario, name);
        }
    }

    private void facts(UseCaseEntity useCase, UseCaseScenarioEntity scenario, String name) {
        var before = "The scenario '" + name + "' ";
        values(useCase, before, "what the use case receives", useCase.inputModelId(), scenario.when(), true);
        values(useCase, before, "what the use case answers", useCase.outputModelId(), scenario.result(), true);
        for (var fact : scenario.given()) {
            if (fact.invariantId() != null) {
                add(LintSeverity.WARNING, useCase, before + "has a rule in 'given': a rule only refuses, it goes in 'then'.");
            }
        }
        Stream.concat(scenario.given().stream(), scenario.then().stream()).forEach(fact -> fact(useCase, before, fact));
    }

    private void fact(UseCaseEntity useCase, String before, ScenarioFactEntity fact) {
        var given = Stream.of(fact.eventId(), fact.aggregateId(), fact.invariantId()).filter(id -> id != null && !id.isBlank()).count();
        if (given != 1) {
            add(LintSeverity.WARNING, useCase, before + "has a line in 'given' or 'then' that does not name exactly one thing: "
                    + "an event, an aggregate or a rule.");
            return;
        }
        var element = named.of(fact);
        if (element != null) values(useCase, before, element.name(), element.modelId(), fact.values(), false);
    }

    /** Whether these are values of the model's fields. {@code own}: the use case's, so having no model is a mistake. */
    private void values(UseCaseEntity useCase, String before, String what, String modelId, Map<String, String> values, boolean own) {
        if (values.isEmpty()) return;
        var fields = fields(modelId, new HashSet<>());
        if (fields == null) {
            if (own && modelId == null) add(LintSeverity.WARNING, useCase, before + "gives values to " + what + ", and it has no model.");
            return;
        }
        values.forEach((path, value) -> {
            // address.city, lines[0].sku: what is checked is the field they start from
            var field = fields.get(path.split("[.\\[]", 2)[0].strip());
            if (field == null) {
                // every aggregate has an id, declared or not
                if (!"id".equals(path)) add(LintSeverity.WARNING, useCase, before + "gives a value to '" + path + "', which " + what + " does not have.");
                return;
            }
            var options = field.enumId() == null || !path.strip().equals(field.name()) ? null : enums.get(field.enumId());
            if (options != null && options.values() != null && !options.values().isEmpty()
                    && options.values().stream().noneMatch(v -> value != null && value.strip().equals(v.name()))) {
                add(LintSeverity.WARNING, useCase, before + "says '" + path + "' of " + what + " is '" + value + "', which is not one of its values.");
            }
        });
    }

    private Map<String, ModelFieldEntity> fields(String modelId, Set<String> seen) {
        var model = modelId == null ? null : models.get(modelId);
        if (model == null || !seen.add(modelId)) return null;
        var fields = new HashMap<String, ModelFieldEntity>();
        for (var mixin : model.mixinModelIds() == null ? List.<String>of() : model.mixinModelIds()) {
            var mixed = fields(mixin, seen);
            if (mixed != null) fields.putAll(mixed);
        }
        if (model.fields() != null) model.fields().forEach(f -> fields.put(f.name(), f));
        return fields;
    }

    private void add(LintSeverity severity, UseCaseEntity useCase, String message) {
        findings.add(new LintFinding("use-case-scenario", severity, "UseCaseEntity", useCase.id(), useCase.name(), message));
    }
}
