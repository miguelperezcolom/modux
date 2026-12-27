package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A use case nobody can get to is said, whoever is allowed to use it. */
@SpringBootTest
class WayInRulesTest {

    @Autowired CommonFileRepository repository;
    @Autowired ModelLintService lint;
    @TempDir Path tmp;

    @Test
    void onlyTheOneWithNoScreenNoApiAndNoCaller() throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), """
                projects:
                - {id: p, name: P, packageName: com.acme.p}
                roles:
                - {id: r, name: Clerk, allowedUseCaseIds: [lost]}
                functionalAnalyses:
                - {id: af, name: A, useCaseIds: [lost, later]}
                useCases:
                - {id: lost, name: Lost}
                - {id: later, name: Later}
                - {id: screen, name: Screen, exposedAsUi: true}
                - {id: api, name: Api, exposedAsRest: true}
                - {id: nightly, name: Nightly}
                - {id: inner, name: Inner}
                - {id: outer, name: Outer, exposedAsRest: true, steps: [{id: s, name: s, type: CallUseCase, useCaseId: inner}]}
                - {id: rule, name: Rule, policy: true}
                scheduledTriggers:
                - {id: t, name: Night, useCaseId: nightly, cronExpression: "0 0 1 * * *"}
                boundedContexts:
                - {id: bc, name: Bc, useCaseIds: [lost, screen, api, nightly, inner, outer, rule], scheduledTriggerIds: [t]}
                """).toString());

        assertThat(lint.lint()).filteredOn(f -> f.ruleId().equals("use-case-without-way-in"))
                .extracting(LintFinding::elementId).containsExactly("lost");
    }
}
