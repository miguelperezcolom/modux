package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.Decisions;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DecisionEntity;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** Decisions that no longer stand, and what still rests on them. They change no code: it is always a warning. */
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
        return findings;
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
