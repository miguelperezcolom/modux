package io.mateu.modux.modeldrivengenerator.e2e;

import java.util.Map;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.GenerateFunctionalAnalysesUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A functional analysis: its document says what resolves each requirement, and the lint what nothing does. */
@SpringBootTest
class FunctionalAnalysisTest {

    @Autowired CommonFileRepository repository;
    @Autowired ModelLintService lint;
    @Autowired GenerateFunctionalAnalysesUseCase analyses;
    @TempDir Path tmp;

    private static final String MODEL = """
            projects:
            - {id: shop, name: Shop, packageName: com.acme.shop%s}
            functionalAnalyses:
            - id: af
              name: Cobro de pedidos
              objective: Charge without anybody's help.
              outOfScope: Refunds.
              requirementIds: [once, fast, receipt]
              useCaseIds: [uc-pay, uc-receipt]
            requirements:
            - {id: once, code: RF-07, name: An order is paid once, resolvedByIds: [uc-pay, inv]}
            - {id: fast, code: RNF-02, name: Paying is quick, kind: NON_FUNCTIONAL, category: performance, evidence: "https://acme.test/load"}
            - {id: receipt, code: rf-07, name: There is a receipt}
            aggregates:
            - {id: order, name: Order, invariants: [{id: inv, name: PaidOnce}]}
            useCases:
            - {id: uc-pay, name: PayOrder, description: Charges the order.}
            - {id: uc-receipt, name: SendReceipt}
            - {id: uc-lost, name: Lost}
            decisions:
            - {id: adr, name: Answer first, status: ACCEPTED}
            archimateRelations:
            - {id: rel, sourceId: adr, targetId: fast, type: realization}
            boundedContexts:
            - {id: bc, name: Payments, useCaseIds: [uc-pay]}
            """;

    private void load(String locale) throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), MODEL.formatted(locale)).toString());
    }

    @Test
    void theDocumentSaysWhatResolvesEachRequirementAndWhatIsMissingFirst() throws Exception {
        load("");
        var files = analyses.writeTo(tmp.resolve("af"));
        assertThat(files).extracting(f -> f.getFileName().toString()).containsExactly("cobro-de-pedidos.md");
        assertThat(Files.readString(files.getFirst())).contains("""
                Unresolved: 1 · Designed: 1 · With evidence: 1 (of 3).

                | Requirement | Kind | State | What resolves it | Scenarios that prove it |
                |---|---|---|---|---|
                | rf-07 · There is a receipt | Functional | **Unresolved** |  |  |
                | RF-07 · An order is paid once | Functional | Designed | PayOrder (use case), PaidOnce |  |
                | RNF-02 · Paying is quick | Non-functional | With evidence | Answer first (decision) |  |
                """, """
                | PayOrder | Charges the order. | Payments | RF-07 |
                | SendReceipt |  | _Not designed yet_ |  |
                """, "## Out of scope\n\nRefunds.", "how it is known to be met", "Evidence (made outside modux)");
    }

    @Test
    void theImpactMapSaysWhoGetsWhat() throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), MODEL.formatted("")
                + "roles:\n- {id: buyer, name: 'Buyer \"B\"', allowedUseCaseIds: [uc-pay]}\n").toString());
        assertThat(Files.readString(analyses.writeTo(tmp.resolve("af")).getFirst())).contains("""
                ## Impact map

                ```mermaid
                flowchart LR
                    n0(["Cobro de pedidos"]):::store
                    n1["PayOrder"]:::container
                    n2["RF-07 · An order is paid once"]:::external
                    n3(["Buyer #quot;B#quot;"]):::person
                    n4["rf-07 · There is a receipt"]:::external
                    n0 --> n3
                    n3 --> n2
                    n2 --> n1
                    n0 -.-> n4
                """);
        // nothing to draw until a use case gives something
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), MODEL.formatted("").replace("[uc-pay, inv]", "[inv]")).toString());
        assertThat(Files.readString(analyses.writeTo(tmp.resolve("af")).getFirst())).doesNotContain("Impact map", "```mermaid");
    }

    @Test
    void aRequirementIsProvenOnlyWhenAllItsScenariosPass() throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), MODEL.formatted("").replace("name: SendReceipt}",
                "name: SendReceipt, scenarios: [{id: s1, name: Sent, text: a, requirementIds: [receipt, fast]}, {id: s2, name: Again, text: b, requirementIds: [receipt]}]}")).toString());
        assertThat(lint.lint()).filteredOn(f -> "requirement-unresolved".equals(f.ruleId())).isEmpty();
        var passes = ScenarioOutcome.PASSES;
        assertThat(state("receipt", Map.of())).isEqualTo("Pending");
        assertThat(state("receipt", Map.of("uc-receipt/s1", passes))).isEqualTo("Pending");
        assertThat(state("receipt", Map.of("uc-receipt/s1", passes, "uc-receipt/s2", ScenarioOutcome.FAILS))).isEqualTo("**Fails**");
        assertThat(state("receipt", Map.of("uc-receipt/s1", passes, "uc-receipt/s2", passes))).isEqualTo("Proven");
        // evidence does not make up for a scenario that is not there yet
        assertThat(state("quick", Map.of())).isEqualTo("Pending");
        assertThat(Files.readString(tmp.resolve("af/cobro-de-pedidos.md"))).contains("| SendReceipt (use case) | SendReceipt: Sent (pending), SendReceipt: Again (pending) |");
    }

    private String state(String requirement, Map<String, ScenarioOutcome> outcomes) throws Exception {
        return Files.readString(analyses.writeTo(tmp.resolve("af"), outcomes).getFirst()).lines()
                .filter(l -> l.startsWith("| R") || l.startsWith("| r")).filter(l -> l.split("\\|")[1].contains(requirement)).findFirst().orElseThrow().split("\\|")[3].strip();
    }

    @Test
    void aScenarioCannotProveARequirementThatIsNotThere() throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), MODEL.formatted("").replace("name: SendReceipt}",
                "name: SendReceipt, scenarios: [{id: s1, name: Sent, text: a, requirementIds: [gone]}]}")).toString());
        assertThat(lint.lint()).anyMatch(f -> f.severity() == LintSeverity.ERROR && f.message().contains("gone"));
    }

    @Test
    void itSpeaksTheLanguageOfTheProject() throws Exception {
        load(", defaultLocale: es");
        assertThat(Files.readString(analyses.writeTo(tmp.resolve("af")).getFirst())).contains("## Trazabilidad", "**Sin resolver**", "_Por diseñar_", "PayOrder (caso de uso)");
    }

    @Test
    void theLintSaysWhatNothingResolvesAndLeavesAloneWhatIsStillToBeDesigned() throws Exception {
        load("");
        var findings = lint.lint();
        assertThat(findings).filteredOn(f -> f.ruleId().startsWith("requirement-")).extracting(LintFinding::ruleId, LintFinding::elementId)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("requirement-unresolved", "receipt"),
                        org.assertj.core.groups.Tuple.tuple("requirement-without-criterion", "fast"),
                        org.assertj.core.groups.Tuple.tuple("requirement-code", "receipt"));
        assertThat(findings).filteredOn(f -> "orphan-use-case".equals(f.ruleId())).extracting(LintFinding::elementId).containsExactly("uc-lost");
        assertThat(findings).filteredOn(f -> "unsafe-name".equals(f.ruleId()) || "referential-integrity".equals(f.ruleId())).isEmpty();
    }
}
