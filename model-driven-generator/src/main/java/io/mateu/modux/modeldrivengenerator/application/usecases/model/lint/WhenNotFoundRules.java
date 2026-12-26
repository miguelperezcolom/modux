package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowStepEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * A step's {@code whenNotFound} is {@code END} or the id of another step of its workflow (the way
 * to take when the lookup finds nothing): anything else would be silently ignored.
 */
public final class WhenNotFoundRules {

    private WhenNotFoundRules() {
    }

    public static List<LintFinding> check(Collection<Object> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof WorkflowEntity workflow) || workflow.steps() == null) continue;
            var ids = workflow.steps().stream().map(WorkflowStepEntity::id).toList();
            for (var step : workflow.steps()) {
                var instead = step.whenNotFound();
                if (instead == null || instead.isBlank() || "END".equals(instead)) continue;
                if (!ids.contains(instead) || instead.equals(step.id())) {
                    findings.add(new LintFinding("when-not-found", LintSeverity.ERROR, "WorkflowEntity", workflow.id(),
                            workflow.name(), "Step '" + step.id() + "': whenNotFound '" + instead
                                    + "' is neither END nor another step of the workflow."));
                }
            }
        }
        return findings;
    }
}
