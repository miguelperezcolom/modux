package io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf;

import java.util.List;

/** How a requirement stands, what needs attention first. It is worked out: nobody can write it. */
public enum RequirementState {
    FAILS("Falla", "Fails"),
    UNRESOLVED("Sin resolver", "Unresolved"),
    PENDING("Pendiente", "Pending"),
    DESIGNED("Diseñado", "Designed"),
    /** Somebody's word: modux has not seen it pass. */
    EVIDENCED("Con evidencia", "With evidence"),
    PROVEN("Probado", "Proven");

    final String es;
    final String en;

    RequirementState(String es, String en) {
        this.es = es;
        this.en = en;
    }

    /** What it takes to be proven is that all its scenarios pass, not one of them. */
    static RequirementState of(boolean resolved, boolean evidence, List<ScenarioOutcome> scenarios) {
        if (scenarios.contains(ScenarioOutcome.FAILS)) return FAILS;
        if (!resolved) return UNRESOLVED;
        if (scenarios.contains(ScenarioOutcome.PENDING)) return PENDING;
        if (!scenarios.isEmpty()) return PROVEN;
        return evidence ? EVIDENCED : DESIGNED;
    }
}
