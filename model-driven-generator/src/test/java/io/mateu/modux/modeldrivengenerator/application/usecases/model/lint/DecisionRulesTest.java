package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.Decisions;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DecisionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ElementState;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.HlaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus.ACCEPTED;
import static io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus.DEPRECATED;
import static io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus.PROPOSED;
import static io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus.SUPERSEDED;
import static org.assertj.core.api.Assertions.assertThat;

class DecisionRulesTest {

    private static DecisionEntity decision(String id, DecisionStatus status, String... supersedes) {
        return new DecisionEntity(id, id.toUpperCase(), "What.", "Why.", status, null, null, List.of(supersedes), null);
    }

    private static ExternalSystemEntity bank(String... decisions) {
        return ExternalSystemEntity.builder().id("bank").name("Bank").decisionIds(List.of(decisions)).build();
    }

    private static List<String> check(Object... elements) {
        return DecisionRules.check(List.of(elements)).stream().map(f -> f.ruleId() + " " + f.elementId() + ": " + f.message()).toList();
    }

    @Test
    void whatRestsOnADecisionThatNoLongerStandsIsTold() {
        assertThat(check(bank("a"), decision("a", ACCEPTED))).isEmpty();
        assertThat(check(bank("a"), decision("a", DEPRECATED))).singleElement().asString().startsWith("stale-decision bank: It rests on the decision 'A', which was withdrawn.");
        assertThat(check(bank("a"), decision("a", SUPERSEDED))).singleElement().asString().contains("which was superseded. See");
        assertThat(check(HlaEntity.builder().id("h").name("H").decisionIds(List.of("a")).build(), decision("a", DEPRECATED))).hasSize(1);
        assertThat(check(RequirementEntity.builder().id("r").name("R").resolvedByIds(List.of("a")).build(), decision("a", DEPRECATED))).hasSize(1);
    }

    @Test
    void theOneThatTakesItsPlaceIsEnough() {
        assertThat(check(bank("a"), decision("a", ACCEPTED), decision("b", ACCEPTED, "a"))).singleElement().asString().contains("superseded by 'B'");
        // what stands today is told, not the step in between
        assertThat(check(bank("a"), decision("a", ACCEPTED), decision("b", ACCEPTED, "a"), decision("c", ACCEPTED, "b"))).singleElement().asString().contains("superseded by 'C'");
        // it is still being thought about
        assertThat(check(bank("a"), decision("a", ACCEPTED), decision("b", PROPOSED, "a"))).isEmpty();
        // citing both is telling the history
        assertThat(check(bank("a", "b"), decision("a", ACCEPTED), decision("b", ACCEPTED, "a"))).isEmpty();
        // it is on its way out
        assertThat(check(bank("a").toBuilder().state(ElementState.DEPRECATED).build(), decision("a", DEPRECATED))).isEmpty();
    }

    @Test
    void aLoopIsToldAndEnds() {
        assertThat(check(bank("a"), decision("a", ACCEPTED, "b"), decision("b", ACCEPTED, "a")))
                .anyMatch(f -> f.startsWith("decision-loop a")).anyMatch(f -> f.startsWith("decision-loop b"));
        assertThat(check(decision("a", ACCEPTED, "a"))).singleElement().asString().startsWith("decision-loop a");
        assertThat(new Decisions(List.of(decision("d10", ACCEPTED), decision("d2", ACCEPTED))).all()).extracting(DecisionEntity::id).containsExactly("d2", "d10");
    }
}
