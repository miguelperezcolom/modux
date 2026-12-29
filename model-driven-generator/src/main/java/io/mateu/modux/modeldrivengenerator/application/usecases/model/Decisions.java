package io.mateu.modux.modeldrivengenerator.application.usecases.model;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ArchimateRelationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DecisionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DecisionRuleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How the architecture decisions stand. A decision says which ones it takes the place of
 * ({@code supersedesDecisionIds}); from then on those are superseded, whatever their status says:
 * nobody has to write it twice. One that is only proposed takes no place yet.
 */
public final class Decisions {

    /** What a review writes in {@code source} for an element that cannot cite decisions. */
    private static final String TARGET = "modux:target:";

    private final Map<String, DecisionEntity> byId = new LinkedHashMap<>();
    private final Map<String, List<DecisionEntity>> successors = new LinkedHashMap<>();
    private final List<Object> elements;

    public Decisions(Collection<?> elements) {
        this.elements = List.copyOf(elements);
        this.elements.stream().filter(DecisionEntity.class::isInstance).map(DecisionEntity.class::cast)
                .sorted(Comparator.comparingInt((DecisionEntity d) -> d.id() == null ? 0 : d.id().length()).thenComparing(d -> d.id() == null ? "" : d.id()))
                .forEach(d -> byId.put(d.id(), d));
        for (var d : byId.values()) {
            if (d.status() == DecisionStatus.PROPOSED) continue;
            d.supersedesDecisionIds().stream().distinct().filter(id -> !id.equals(d.id())).forEach(id -> successors.computeIfAbsent(id, k -> new ArrayList<>()).add(d));
        }
    }

    /** By id, the short ones first: d2 goes before d10. */
    public List<DecisionEntity> all() {
        return List.copyOf(byId.values());
    }

    /** What took its place, directly. */
    public List<DecisionEntity> successors(String id) {
        return List.copyOf(successors.getOrDefault(id, List.of()));
    }

    /** Null when it says none and nothing took its place. */
    public DecisionStatus status(DecisionEntity d) {
        return successors.containsKey(d.id()) ? DecisionStatus.SUPERSEDED : d.status();
    }

    /** The same decision with the status it really has. */
    public DecisionEntity told(DecisionEntity d) {
        return status(d) == d.status() ? d : d.toBuilder().status(status(d)).build();
    }

    /** Who rests on it: what cites it and the requirements it resolves. What only draws it does not. */
    public List<Object> citedBy(String id) {
        var target = byId.containsKey(id) && byId.get(id).source() != null && byId.get(id).source().startsWith(TARGET)
                ? byId.get(id).source().substring(TARGET.length()) : null;
        return elements.stream().filter(e -> cites(e, id) || target != null && target.equals(FutureElements.idOf(e))).toList();
    }

    private boolean cites(Object e, String id) {
        if (e instanceof DecisionEntity) return false;
        if (e instanceof RequirementEntity r && elements.stream().anyMatch(a -> a instanceof ArchimateRelationEntity x
                && "realization".equalsIgnoreCase(x.type()) && id.equals(x.sourceId()) && r.id().equals(x.targetId()))) return true;
        return CatalogReflection.references(e).stream().anyMatch(r -> r.id().equals(id)
                && (r.path().endsWith("decisionIds") || r.path().endsWith("resolvedByIds")));
    }

    /** An element that rests on a decision that no longer stands, and what took its place, if anything did. */
    public record Stale(Object element, DecisionEntity decision, List<DecisionEntity> current) {}

    /** Citing also what took its place is telling the history, not resting on the old one. */
    public List<Stale> stale() {
        var out = new ArrayList<Stale>();
        var leaving = new DeprecatedElements(elements).ids();
        for (var d : byId.values()) {
            var status = status(d);
            if (status != DecisionStatus.SUPERSEDED && status != DecisionStatus.DEPRECATED) continue;
            var later = later(d.id());
            var current = later.stream().map(byId::get).filter(x -> status(x) != DecisionStatus.SUPERSEDED && status(x) != DecisionStatus.DEPRECATED).toList();
            for (var e : citedBy(d.id())) {
                if (leaving.contains(FutureElements.idOf(e)) || later.stream().anyMatch(id -> cites(e, id))) continue;
                out.add(new Stale(e, d, current));
            }
        }
        return out;
    }

    /** A rule as a sentence; empty when one of its ends has no name to be told by. */
    public static String words(DecisionRuleEntity rule, java.util.function.UnaryOperator<String> name, boolean es) {
        var from = names(rule.fromIds(), name, es);
        var to = names(rule.toIds(), name, es);
        if (rule.kind() == null || from == null || to == null) return "";
        var many = rule.fromIds().size() > 1;
        return switch (rule.kind()) {
            case NO_CALLS -> from + (es ? many ? " no llaman a " : " no llama a " : many ? " do not call " : " does not call ") + to;
            case NO_DEPENDENCY -> from + (es ? many ? " no dependen en nada de " : " no depende en nada de " : many ? " do not depend on " : " does not depend on ") + to + (es ? "" : " in any way");
            case ONLY_FROM -> es ? "A " + to + " solo le llama " + from : "Only " + from + (many ? " call " : " calls ") + to;
        };
    }

    private static String names(List<String> ids, java.util.function.UnaryOperator<String> name, boolean es) {
        var names = ids.stream().map(name).toList();
        if (names.isEmpty() || names.stream().anyMatch(n -> n == null || n.isBlank())) return null;
        return names.size() == 1 ? names.getFirst() : String.join(", ", names.subList(0, names.size() - 1)) + (es ? " y " : " and ") + names.getLast();
    }

    /** Decisions that end up taking their own place. */
    public List<DecisionEntity> loops() {
        return byId.values().stream().filter(d -> d.supersedesDecisionIds().contains(d.id()) || later(d.id()).contains(d.id())).toList();
    }

    /** Everything that came after it, however many steps later. */
    private Set<String> later(String id) {
        var out = new LinkedHashSet<String>();
        var pending = new java.util.ArrayDeque<>(successors(id));
        while (!pending.isEmpty()) {
            var next = pending.poll();
            if (out.add(next.id())) pending.addAll(successors(next.id()));
        }
        return out;
    }
}
