package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.workflow.EventConductorWorkflowDefinition;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** The deadline of a human task the engine could not run: said here, before the generation refuses it. */
public final class HumanDeadlineRules {

    private HumanDeadlineRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof WorkflowEntity workflow) || workflow.steps() == null) continue;
            for (var step : workflow.steps()) {
                if (!"USER_TASK".equals(step.type())) continue;
                EventConductorWorkflowDefinition.humanTaskProblem(step).ifPresent(problem -> findings.add(new LintFinding(
                        "human-task-deadline", LintSeverity.ERROR, "WorkflowEntity", workflow.id(), workflow.name(), problem + ".")));
            }
        }
        return findings;
    }
}
