package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApplicationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EntityEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.IntegrationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScenarioFactEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseScenarioEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ValueObjectEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The elements a scenario may name, by id, and the scenario said in words with their names. */
public final class ScenarioElements {

    /** @param modelId the model with its fields; null when it has none */
    record Named(String name, String modelId) {}

    final Map<String, Named> events = new HashMap<>();
    final Map<String, Named> aggregates = new HashMap<>();
    final Map<String, Named> invariants = new HashMap<>();

    public ScenarioElements(Collection<?> elements) {
        for (var element : elements) {
            switch (element) {
                case DomainEventEntity e -> events.put(e.id(), new Named(e.name(), e.modelId()));
                case ApplicationEventEntity e -> events.put(e.id(), new Named(e.name(), e.modelId()));
                case IntegrationEventEntity e -> events.put(e.id(), new Named(e.name(), e.payloadModelId()));
                case AggregateEntity a -> {
                    aggregates.put(a.id(), new Named(a.name(), a.modelId()));
                    rules(a.invariants());
                }
                case EntityEntity e -> rules(e.invariants());
                case ValueObjectEntity v -> rules(v.invariants());
                case BoundedContextEntity c -> rules(c.invariants());
                case null, default -> { }
            }
        }
    }

    private void rules(List<InvariantEntity> rules) {
        if (rules != null) rules.forEach(r -> invariants.put(r.id(), new Named(r.name(), null)));
    }

    /** What the fact names, or null when it is nothing of the model. */
    Named of(ScenarioFactEntity fact) {
        return fact.eventId() != null ? events.get(fact.eventId())
                : fact.aggregateId() != null ? aggregates.get(fact.aggregateId())
                : fact.invariantId() != null ? invariants.get(fact.invariantId()) : null;
    }

    /** All the scenario says, one thing per line: its own words first. Empty when it says nothing that can be checked. */
    public String text(UseCaseEntity useCase, UseCaseScenarioEntity scenario) {
        var lines = new ArrayList<String>();
        if (scenario.text() != null && !scenario.text().isBlank()) lines.add(scenario.text().strip());
        if (lines.isEmpty() && scenario.then().isEmpty() && scenario.result().isEmpty()) return "";
        scenario.given().forEach(f -> lines.add("Given " + said(f)));
        if (!scenario.given().isEmpty() || !scenario.when().isEmpty() || !scenario.then().isEmpty() || !scenario.result().isEmpty()) {
            lines.add("When " + useCase.name() + values(scenario.when()));
        }
        scenario.then().forEach(f -> lines.add("Then " + (f.invariantId() != null ? "it is refused by the rule " : "") + said(f)));
        if (!scenario.result().isEmpty()) lines.add("Then it answers" + values(scenario.result()));
        return String.join("\n", lines);
    }

    private String said(ScenarioFactEntity fact) {
        var named = of(fact);
        var id = fact.eventId() != null ? fact.eventId() : fact.aggregateId() != null ? fact.aggregateId() : fact.invariantId();
        return (named == null || named.name() == null ? String.valueOf(id) : named.name())
                + (fact.eventId() != null ? " has happened" : "") + values(fact.values());
    }

    private static String values(Map<String, String> values) {
        return values.isEmpty() ? "" : values.entrySet().stream()
                .map(e -> e.getKey() + " = " + e.getValue()).collect(Collectors.joining(", ", ": ", ""));
    }
}
