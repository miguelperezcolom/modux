package io.mateu.modux.modeldrivengenerator.application.usecases.workflow;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProcessEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SagaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SagaStepEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowStepEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * What a process or a saga is, said as a workflow: same id, its sequence as a chain of steps. The
 * editor's migration saves it in the model; the generator uses it as it is, for a model that still has them.
 */
public final class Fusion {

    private Fusion() {
    }

    /** Human steps carry role, deadline and escalation; every step, what undoes it. */
    public static WorkflowEntity workflowOf(ProcessEntity process) {
        var steps = new ArrayList<WorkflowStepEntity>();
        String previous = null;
        for (var st : process.steps()) {
            steps.add(WorkflowStepEntity.builder()
                    .id(st.id())
                    .name(st.name())
                    .targetUseCaseId(st.useCaseId())
                    .dependsOnStepIds(previous == null ? List.of() : List.of(previous))
                    .description(st.description())
                    .roleId(st.roleId())
                    .deadline(st.deadline())
                    .escalationRoleId(st.escalationRoleId())
                    .compensationUseCaseId(st.compensationUseCaseId())
                    .build());
            previous = st.id();
        }
        return new WorkflowEntity(process.id(), process.name(), process.description(),
                process.triggerAggregateId(), null, null, process.triggerEvent(),
                steps, process.onCompletionEventName(), process.decisionIds(), null);
    }

    /**
     * Each step's compensation is the USE CASE of its compensating step; pure compensation steps leave
     * the chain. A saga names the events that start it by their id; a workflow, by their name.
     */
    public static WorkflowEntity workflowOf(SagaEntity saga, ModelStore repository) {
        var steps = saga.steps() == null ? List.<SagaStepEntity>of() : saga.steps();
        var byId = new HashMap<String, SagaStepEntity>();
        steps.forEach(st -> byId.put(st.id(), st));
        var compensators = steps.stream().map(SagaStepEntity::compensatingStepId).filter(Objects::nonNull).collect(Collectors.toSet());
        var chain = new ArrayList<WorkflowStepEntity>();
        String previous = null;
        for (var st : steps) {
            if (compensators.contains(st.id())) continue; // pure compensation: lives on the step it undoes
            var compensating = st.compensatingStepId() == null ? null : byId.get(st.compensatingStepId());
            var detail = new ArrayList<String>();
            if (st.aggregateId() != null) {
                detail.add("opera sobre " + st.aggregateId() + (st.operationId() != null ? "." + st.operationId() : ""));
            }
            if (st.gatewayId() != null) detail.add("llama al gateway " + st.gatewayId());
            if (compensating != null && compensating.useCaseId() == null) {
                detail.add("compensaba con el paso " + compensating.name());
            }
            chain.add(WorkflowStepEntity.builder()
                    .id(st.id())
                    .name(st.name())
                    .targetUseCaseId(st.useCaseId())
                    .dependsOnStepIds(previous == null ? List.of() : List.of(previous))
                    .compensationUseCaseId(compensating == null ? null : compensating.useCaseId())
                    .description(detail.isEmpty() ? null : String.join(" · ", detail))
                    .build());
            previous = st.id();
        }
        var triggers = (saga.triggeringEventIds() == null ? List.<String>of() : saga.triggeringEventIds()).stream()
                .map(id -> repository.findById(id, DomainEventEntity.class).map(DomainEventEntity::name).orElse(id)).toList();
        var notes = new ArrayList<String>();
        if (triggers.size() > 1) notes.add("también la disparaban: " + String.join(", ", triggers.subList(1, triggers.size())));
        if (saga.timeoutMs() != null) notes.add("timeout de la saga: " + saga.timeoutMs() + " ms");
        if (saga.maxRetries() != null) notes.add("reintentos: " + saga.maxRetries());
        if (saga.deadLetterQueue() != null) notes.add("DLQ: " + saga.deadLetterQueue());
        return new WorkflowEntity(saga.id(), saga.name(), notes.isEmpty() ? null : String.join(" · ", notes),
                null, null, null, triggers.isEmpty() ? null : triggers.getFirst(), chain, null, List.of(), null);
    }

    /** Whether the engine can run all of it: each step, and what undoes it, is a use case. */
    public static boolean runs(SagaEntity saga) {
        return saga.steps() != null && !saga.steps().isEmpty()
                && saga.steps().stream().allMatch(st -> st.useCaseId() != null && !st.useCaseId().isBlank());
    }
}
