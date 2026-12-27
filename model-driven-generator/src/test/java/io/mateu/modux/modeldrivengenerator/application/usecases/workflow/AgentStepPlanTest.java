package io.mateu.modux.modeldrivengenerator.application.usecases.workflow;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayBranchConditionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowGatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowStepEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentStepPlanTest {
    private final WorkflowStepEntity agent = WorkflowStepEntity.builder().id("assess-order").agentId("agent").build();
    private final WorkflowStepEntity accept = WorkflowStepEntity.builder().id("accept").targetUseCaseId("submit").build();
    private final WorkflowStepEntity review = WorkflowStepEntity.builder().id("review").build();
    private final EventConductorWorkflowDefinition.Runtime runtime = new EventConductorWorkflowDefinition.Runtime(
            id -> new EventConductorWorkflowDefinition.UseCaseCall("orders", "/submit", List.of("decision", "orderId")),
            id -> List.of("orderId"), id -> id, id -> id, id -> List.of("decision", "valid"),
            (event, items) -> List.of(), (id, field) -> field.equals("valid") ? "boolean" : "string");

    private WorkflowGatewayEntity choice(String expression) {
        return WorkflowGatewayEntity.builder().id("choice").type("SPLIT").semantics("EXCLUSIVE")
                .sourceIds(List.of(agent.id())).targetIds(List.of("accept", "review"))
                .branchConditions(List.of(new GatewayBranchConditionEntity("accept", expression))).build();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> run(List<WorkflowStepEntity> steps, WorkflowGatewayEntity... gateways) {
        var model = WorkflowEntity.builder().name("order").triggerEvent("OrderSubmitted").steps(steps).build();
        return (List<Map<String,Object>>) EventConductorWorkflowDefinition.runnable(
                model, List.of(gateways), id -> null, "orders", runtime).get("steps");
    }

    @Test
    void aReorderedWorkflowStillConsumesTheAnswerAndRoutesToFixedSteps() {
        var choice = choice("json:parse(assessOrder).decision == 'accept'");
        var steps = run(List.of(accept, review, agent), choice);
        var submit = steps.stream().filter(s -> "accept".equals(s.get("id"))).findFirst().orElseThrow();
        assertThat(((Map<?,?>)submit.get("http")).get("body")).isEqualTo(Map.of(
                "decision", "${json:parse(assessOrder).decision}", "orderId", "${orderId}"));
        assertThat(submit.get("preconditions")).isEqualTo(List.of(Map.of("stepId","choice",
                "expression", "json:parse(assessOrder).decision == 'accept'")));
        assertThat(steps).anySatisfy(s -> assertThat(s).containsEntry("id", "review").containsEntry("preconditionStepId", "choice"));
        assertThat(steps).anySatisfy(s -> assertThat(s).containsEntry("type","AGENT")
                .containsEntry("maxSuccessfulExecutions",1).containsEntry("retries",0).containsEntry("timeout","PT5M"));
    }

    @Test
    void rejectsUnboundOrAmbiguousAnswersAndUnboundedRuns() {
        for (var bad : List.of(agent.toBuilder().deadline("P4D").build(), agent.toBuilder().deadline("PT0S").build(),
                agent.toBuilder().maxSuccessfulExecutions(0).build(), agent.toBuilder().id("order-id").build(),
                agent.toBuilder().roleId("staff").build(), agent.toBuilder().targetUseCaseId("submit").build())) {
            assertThatThrownBy(() -> run(List.of(bad))).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> run(List.of(agent, accept))).hasMessageContaining("no guaranteed");
        assertThatThrownBy(() -> run(List.of(agent, agent.toBuilder().id("assessOrder").build())))
                .hasMessageContaining("overlapping");
        var second = agent.toBuilder().id("again").dependsOnStepIds(List.of(agent.id())).build();
        assertThatThrownBy(() -> run(List.of(agent, second, accept.toBuilder().dependsOnStepIds(List.of("again")).build())))
                .hasMessageContaining("multiple possible");
    }

    @Test
    void answersMustExistOnEveryPathThroughAnAnyJoin() {
        var join = WorkflowGatewayEntity.builder().id("joined").type("JOIN").semantics("ANY")
                .sourceIds(List.of(agent.id(), review.id())).targetIds(List.of(accept.id())).build();
        var steps = List.of(agent, review, accept);
        assertThatThrownBy(() -> run(steps, join)).hasMessageContaining("no guaranteed agent answer");
        run(steps, join.toBuilder().semantics("ALL").build());
        var cycle = agent.toBuilder().dependsOnStepIds(List.of(agent.id())).build();
        assertThatThrownBy(() -> run(List.of(cycle))).hasMessageContaining("cyclic");
    }

    @Test
    void rejectsUnknownFieldsDynamicRoutesDuplicatePredicatesAndMissingFallbacks() {
        var steps = List.of(agent, accept, review);
        run(steps, choice("json:parse(assessOrder).valid == true"));
        for (String bad : List.of("", "json:parse(assessOrder).unknown == true",
                "json:parse(assessOrder).valid == 'yes'", "json:parse(assessOrder).decision",
                "json:parse(other).decision == 'accept'")) {
            assertThatThrownBy(() -> run(steps, choice(bad))).isInstanceOf(IllegalArgumentException.class);
        }
        var branch = choice("json:parse(assessOrder).valid == true");
        var condition = branch.branchConditions().getFirst();
        for (var other : List.of("json:parse(assessOrder).valid == true", "json:parse(assessOrder).valid == false")) {
            var both = branch.toBuilder().branchConditions(List.of(condition, new GatewayBranchConditionEntity("review", other))).build();
            assertThatThrownBy(() -> run(steps, both)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
