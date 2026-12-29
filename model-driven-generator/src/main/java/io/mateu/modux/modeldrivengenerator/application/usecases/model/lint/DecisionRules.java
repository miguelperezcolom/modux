package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.ContextUses;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.Decisions;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DecisionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DecisionRuleEntity;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Decisions that no longer stand, with what still rests on them, and what does not keep to the rules of those that do. */
public final class DecisionRules {

    private DecisionRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        var decisions = new Decisions(elements);
        for (var d : decisions.loops()) {
            findings.add(new LintFinding("decision-loop", LintSeverity.WARNING, "DecisionEntity", d.id(), d.name(),
                    "It ends up taking its own place: look at what it supersedes (supersedesDecisionIds)."));
        }
        for (var s : decisions.stale()) {
            var id = s.element() instanceof Identifiable i ? i.id() : "";
            findings.add(new LintFinding("stale-decision", LintSeverity.WARNING, s.element().getClass().getSimpleName(), id, name(s.element(), id),
                    "It rests on the decision '" + label(s.decision()) + "', which " + (decisions.status(s.decision()) == DecisionStatus.DEPRECATED ? "was withdrawn"
                            : "was superseded" + (s.current().isEmpty() ? "" : " by " + s.current().stream().map(d -> "'" + label(d) + "'").collect(Collectors.joining(" and "))))
                            + ". See whether it still holds, and cite the one that does."));
        }
        findings.addAll(broken(elements, decisions));
        return findings;
    }

    /** Who does not keep to the rules of a decision: an error if it is accepted, a warning while it is being thought about. */
    private static List<LintFinding> broken(Collection<?> elements, Decisions decisions) {
        var findings = new ArrayList<LintFinding>();
        if (checked(decisions).isEmpty()) return findings;
        var uses = new ContextUses(elements);
        for (var d : checked(decisions)) {
            var accepted = d.status() == DecisionStatus.ACCEPTED;
            var told = new HashSet<String>();
            for (var rule : d.rules()) for (var use : breaking(rule, uses)) {
                var id = use.element() instanceof Identifiable i ? i.id() : "";
                if (!told.add(id + " " + use.from() + " " + use.to() + " " + use.target())) continue;
                var excepted = rule.exceptIds().contains(id);
                var what = "'" + uses.name(use.from()) + "' " + (use.call() ? "calls" : "depends on") + " '" + uses.name(use.to()) + "' here (" + use.target() + ")";
                findings.add(new LintFinding("decision-broken", accepted && !excepted ? LintSeverity.ERROR : LintSeverity.WARNING,
                        use.element().getClass().getSimpleName(), id, name(use.element(), id), what
                        + (accepted ? ", against the decision '" : ". It would go against the proposed decision '") + label(d) + "'"
                        + (d.rationale() == null || d.rationale().isBlank() ? "." : ": " + d.rationale().strip().replaceAll("\\s+", " "))
                        + (accepted && excepted ? " It is one of its exceptions." : "")));
            }
        }
        return findings;
    }

    /** Rules that say nothing that can be checked, and exceptions nobody needs. Of the whole model, with what is planned: a rule may be about it. */
    public static List<LintFinding> written(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        var decisions = new Decisions(elements);
        if (checked(decisions).isEmpty()) return findings;
        var uses = new ContextUses(elements);
        for (var d : checked(decisions)) {
            for (var rule : d.rules()) {
                var wrong = Stream.concat(rule.fromIds().stream(), rule.toIds().stream()).filter(id -> !uses.isEnd(id)).distinct().map(id -> "'" + uses.name(id) + "'").toList();
                var why = rule.kind() == null ? "it does not say what it asks for (kind)"
                        : rule.fromIds().isEmpty() || rule.toIds().isEmpty() ? "it does not say between whom (fromIds, toIds)"
                        : !wrong.isEmpty() ? String.join(", ", wrong) + " is not a context, a service or an external system" : null;
                if (why != null) {
                    findings.add(new LintFinding("decision-rule", d.status() == DecisionStatus.ACCEPTED ? LintSeverity.ERROR : LintSeverity.WARNING,
                            "DecisionEntity", d.id(), d.name(), "One of its rules cannot be checked: " + why + "."));
                    continue;
                }
                var breaking = breaking(rule, uses).stream().map(u -> u.element() instanceof Identifiable i ? i.id() : "").toList();
                rule.exceptIds().stream().distinct().filter(id -> !breaking.contains(id)).forEach(id -> findings.add(new LintFinding("decision-exception",
                        LintSeverity.WARNING, "DecisionEntity", d.id(), d.name(), "'" + uses.name(id) + "' keeps to it: take it out of the exceptions (exceptIds).")));
            }
        }
        return findings;
    }

    /** Those with rules that stand or may come to. */
    private static List<DecisionEntity> checked(Decisions decisions) {
        return decisions.all().stream().filter(d -> !d.rules().isEmpty() && decisions.status(d) != DecisionStatus.SUPERSEDED && decisions.status(d) != DecisionStatus.DEPRECATED).toList();
    }

    private static List<ContextUses.Use> breaking(DecisionRuleEntity rule, ContextUses uses) {
        if (rule.kind() == null) return List.of();
        var from = uses.ends(rule.fromIds());
        var to = uses.ends(rule.toIds());
        return uses.all().stream().filter(u -> to.contains(u.to()) && switch (rule.kind()) {
            case NO_CALLS -> u.call() && from.contains(u.from());
            case NO_DEPENDENCY -> from.contains(u.from());
            case ONLY_FROM -> u.call() && !from.contains(u.from()) && !to.contains(u.from());
        }).toList();
    }

    private static String label(DecisionEntity d) {
        return d.name() == null || d.name().isBlank() ? d.id() : d.name();
    }

    private static String name(Object element, String id) {
        try {
            return element.getClass().getMethod("name").invoke(element) instanceof String s && !s.isBlank() ? s : id;
        } catch (ReflectiveOperationException e) {
            return id;
        }
    }
}
