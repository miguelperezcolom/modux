package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;

/** A scenario is a test to write: it needs an id to find that test again, and to say what happens. */
public final class ScenarioRules {

    private ScenarioRules() {
    }

    public static List<LintFinding> check(Collection<Object> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof UseCaseEntity useCase) || useCase.scenarios() == null) continue;
            var ids = new HashSet<String>();
            for (var scenario : useCase.scenarios()) {
                var name = scenario.name() == null || scenario.name().isBlank() ? scenario.id() : scenario.name();
                if (scenario.id() == null || scenario.id().isBlank() || !ids.add(scenario.id())) {
                    findings.add(finding(LintSeverity.ERROR, useCase, "The scenario '" + name
                            + "' needs an id of its own: its test is found by it."));
                }
                if (scenario.text() == null || scenario.text().isBlank()) {
                    findings.add(finding(LintSeverity.WARNING, useCase, "The scenario '" + name
                            + "' does not say what happens; no test is generated for it."));
                }
            }
        }
        return findings;
    }

    private static LintFinding finding(LintSeverity severity, UseCaseEntity useCase, String message) {
        return new LintFinding("use-case-scenario", severity, "UseCaseEntity", useCase.id(), useCase.name(), message);
    }
}
