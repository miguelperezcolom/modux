package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AiAgentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.baton.BatonOutputSchema;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * A workflow step done by an agent runs as EventConductor's AGENT step, which only takes agents
 * with a structured output: the agent must exist, be ours, and declare its output model. Otherwise
 * the step would not be an agent step at all.
 */
public final class AgentStepRules {

    private AgentStepRules() {
    }

    public static List<LintFinding> check(Collection<Object> elements) {
        var findings = new ArrayList<LintFinding>();
        var models = new java.util.HashMap<String, ModelEntity>();
        for (Object element : elements) if (element instanceof ModelEntity model) models.put(model.id(), model);
        var agents = elements.stream().filter(AiAgentEntity.class::isInstance).map(AiAgentEntity.class::cast).toList();
        for (var element : elements) {
            if (!(element instanceof WorkflowEntity workflow) || workflow.steps() == null) continue;
            for (var step : workflow.steps()) {
                if (step.agentId() == null || step.agentId().isBlank()) continue;
                var agent = agents.stream().filter(a -> a.id().equals(step.agentId())).findFirst().orElse(null);
                String problem = agent == null ? "names an agent that is not in the model ('" + step.agentId() + "')"
                        : agent.external() ? "names an external agent ('" + agent.name() + "'): only ours run in Baton"
                        : agent.outputModelId() == null || agent.outputModelId().isBlank()
                                ? "is done by '" + agent.name() + "', which declares no output model: a workflow needs"
                                        + " its structured answer (give the agent an outputModelId)"
                                : null;
                if (problem == null) {
                    try {
                        BatonOutputSchema.of(models.get(agent.outputModelId()), models::get);
                    } catch (IllegalArgumentException ex) {
                        problem = ex.getMessage();
                    }
                }
                if (problem != null) {
                    findings.add(new LintFinding("agent-step", LintSeverity.ERROR, "WorkflowEntity", workflow.id(),
                            workflow.name(), "Step '" + step.id() + "' " + problem + "."));
                }
            }
        }
        return findings;
    }
}
