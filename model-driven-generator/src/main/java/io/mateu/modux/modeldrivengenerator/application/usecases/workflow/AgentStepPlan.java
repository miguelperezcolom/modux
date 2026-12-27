package io.mateu.modux.modeldrivengenerator.application.usecases.workflow;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowGatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowStepEntity;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static io.mateu.modux.modeldrivengenerator.application.usecases.workflow.EventConductorWorkflowDefinition.camel;

/** Bind answers by dependency, never by YAML order. The catalogue owns the actual output schemas. */
final class AgentStepPlan {
    private static final Pattern CASE = Pattern.compile(
            "json:parse\\(([A-Za-z_][A-Za-z_0-9]*)\\)\\.([A-Za-z_][A-Za-z_0-9]*)\\s*==\\s*(true|false|'[A-Za-z0-9_-]{1,64}')");
    private final Map<String, WorkflowStepEntity> agents = new LinkedHashMap<>();
    private final Map<String, List<String>> fields = new LinkedHashMap<>();
    private final Map<String, List<String>> predecessors = new HashMap<>();
    private final Set<String> alternatives = new HashSet<>();
    private final Set<String> trigger = new HashSet<>();
    private final Map<String, Set<String>> completed = new HashMap<>();

    AgentStepPlan(WorkflowEntity workflow, List<WorkflowGatewayEntity> gateways,
                  EventConductorWorkflowDefinition.Runtime runtime) {
        if (workflow.steps().stream().noneMatch(s -> named(s.agentId()) || "AGENT".equals(s.type()))) return;
        if (named(workflow.triggerEvent())) trigger.addAll(runtime.fieldsOf().apply(workflow.triggerEvent()));
        var variables = new HashSet<>(trigger);
        variables.addAll(Set.of("businessKey", "true", "false", "null", "new", "return", "var", "for", "while", "if", "else"));
        var ids = new HashSet<>(List.of("start", "finished", "end"));
        var timeoutTargets = new HashSet<String>();
        for (var step : workflow.steps()) {
            if (!named(step.id()) || !ids.add(step.id())) throw invalid(step.id(), "duplicate or reserved step id");
            if (named(step.timeoutStepId())) timeoutTargets.add(step.timeoutStepId());
            if (named(step.targetUseCaseId())) {
                var call = runtime.callOf().apply(step.targetUseCaseId());
                if (call != null && call.outputs() != null) variables.addAll(call.outputs());
                if (named(step.whenNotFound())) variables.add(EventConductorWorkflowDefinition.foundVariableOf(step));
            }
            predecessors.put(step.id(), step.dependsOnStepIds() == null ? List.of() : step.dependsOnStepIds());
        }
        // Timeout paths do not carry the unsuccessful step's answer.
        for (String id : timeoutTargets) predecessors.put(id, List.of());
        for (var step : workflow.steps()) {
            if (!named(step.agentId()) && !"AGENT".equals(step.type())) continue;
            String id = step.id();
            if (!named(step.agentId()) || !named(runtime.agentRefOf().apply(step.agentId()))) {
                throw invalid(id, "requires a published internal agent with an output model");
            }
            if (named(step.targetUseCaseId()) || named(step.roleId()) || step.forEach() != null
                    || step.timer() != null || named(step.whenNotFound())) {
                throw invalid(id, "requires one agent and a single answer");
            }
            String variable = camel(id);
            if (!variable.matches("[A-Za-z_][A-Za-z_0-9]{0,63}") || !variables.add(variable)) {
                throw invalid(id, "invalid or overlapping output variable " + variable);
            }
            var output = runtime.agentOutputsOf().apply(step.agentId());
            if (output == null || output.isEmpty()) throw invalid(id, "requires a nonempty output schema");
            agents.put(id, step);
            fields.put(id, output);
            if (named(step.deadline())) {
                try {
                    var duration = Duration.parse(step.deadline());
                    if (!step.deadline().startsWith("P") || duration.compareTo(Duration.ofSeconds(1)) < 0
                            || duration.compareTo(Duration.ofHours(1)) > 0) throw invalid(id, "requires a timeout from PT1S to PT1H");
                } catch (java.time.format.DateTimeParseException | ArithmeticException ex) {
                    throw invalid(id, "requires an ISO duration");
                }
            }
            if (step.maxSuccessfulExecutions() != null && step.maxSuccessfulExecutions() != 1) {
                throw invalid(id, "allows one successful execution per process");
            }
        }
        var assigned = new HashSet<String>();
        for (var gateway : gateways) {
            if (!ids.add(gateway.id())) throw invalid(gateway.id(), "duplicate gateway id");
            if (!assigned.contains(gateway.id())) predecessors.put(gateway.id(), gateway.sourceIds());
            if ("ANY".equals(gateway.semantics())) alternatives.add(gateway.id());
            for (var target : gateway.targetIds()) {
                if (!assigned.add(target) || timeoutTargets.contains(target)) throw invalid(target, "multiple incoming routes");
                predecessors.put(target, List.of(gateway.id()));
            }
            validateChoice(gateway, workflow, runtime);
        }
        for (String id : agents.keySet()) before(id, new HashSet<>());
    }

    private void validateChoice(WorkflowGatewayEntity gateway, WorkflowEntity workflow,
                                EventConductorWorkflowDefinition.Runtime runtime) {
        if (!"SPLIT".equals(gateway.type()) || !"EXCLUSIVE".equals(gateway.semantics())) return;
        String id = gateway.id();
        var source = gateway.sourceIds().size() == 1 ? agents.get(gateway.sourceIds().getFirst()) : null;
        if (source == null) {
            if (gateway.sourceIds().stream().anyMatch(agents::containsKey)) throw invalid(id, "requires one agent source");
            for (var branch : gateway.branchConditions()) {
                if (named(branch.expression()) && agents.keySet().stream().anyMatch(agent ->
                        Pattern.compile("\\b" + Pattern.quote(camel(agent)) + "\\b").matcher(branch.expression()).find())) {
                    throw invalid(id, "place an answer-based choice directly after its agent");
                }
            }
            return;
        }
        var targets = gateway.targetIds();
        if (targets.size() < 2 || !workflow.steps().stream().map(WorkflowStepEntity::id).toList().containsAll(targets)) {
            throw invalid(id, "requires at least two distinct workflow steps");
        }
        var seen = new HashSet<String>();
        var cases = new HashSet<String>();
        String field = null;
        for (var branch : gateway.branchConditions()) {
            if (!targets.contains(branch.targetId()) || !seen.add(branch.targetId())) throw invalid(id, "unknown or duplicate target");
            if (!named(branch.expression())) continue;
            var match = CASE.matcher(branch.expression().trim());
            if (!match.matches() || !camel(source.id()).equals(match.group(1))
                    || !fields.get(source.id()).contains(match.group(2))) throw invalid(id, "expected a declared agent output equality");
            String literal = match.group(3);
            String expected = literal.startsWith("'") ? "string" : "boolean";
            var type = runtime.agentOutputType().apply(source.agentId(), match.group(2));
            if (!expected.equals(type)) throw invalid(id, "branch literal must match a scalar output type");
            if ((field != null && !field.equals(match.group(2))) || !cases.add(literal)) {
                throw invalid(id, "use distinct literals on a single output field");
            }
            field = match.group(2);
        }
        if (cases.size() != targets.size() - 1) throw invalid(id, "requires exactly one default branch");
    }

    /** At an ANY join only answers produced on every input path are guaranteed to exist. */
    private Set<String> before(String id, Set<String> visiting) {
        if (completed.containsKey(id)) return completed.get(id);
        if (visiting.size() >= 256) throw invalid(id, "agent dependency chain exceeds 256 nodes");
        if (!visiting.add(id)) throw invalid(id, "cyclic agent dependencies");
        var result = new HashSet<String>();
        boolean first = true;
        for (var predecessor : predecessors.getOrDefault(id, List.of())) {
            var path = new HashSet<>(before(predecessor, visiting));
            if (agents.containsKey(predecessor)) path.add(predecessor);
            if (!first && alternatives.contains(id)) result.retainAll(path);
            else result.addAll(path);
            first = false;
        }
        visiting.remove(id);
        completed.put(id, result);
        return result;
    }

    Map<String, String> bindings(String id, List<String> inputs) {
        if (agents.isEmpty()) return Map.of();
        var available = before(id, new HashSet<>());
        var bindings = new HashMap<String, String>();
        for (var field : inputs) {
            boolean declared = false;
            for (var producer : fields.entrySet()) {
                if (!producer.getValue().contains(field)) continue;
                declared = true;
                if (available.contains(producer.getKey()) && bindings.put(field, camel(producer.getKey())) != null) {
                    throw invalid(id, "multiple possible agent answers for " + field);
                }
            }
            if (declared && !bindings.containsKey(field) && !trigger.contains(field)) {
                throw invalid(id, "no guaranteed agent answer for " + field);
            }
        }
        return bindings;
    }

    private static boolean named(String value) { return value != null && !value.isBlank(); }

    private static IllegalArgumentException invalid(String id, String reason) {
        return new IllegalArgumentException("Invalid agent workflow at '" + id + "': " + reason);
    }
}
