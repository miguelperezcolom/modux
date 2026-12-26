package io.mateu.modux.modeldrivengenerator.e2e;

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
                Resolved: 2 of 3.

                | Requirement | Kind | What resolves it |
                |---|---|---|
                | rf-07 · There is a receipt | Functional | **Unresolved** |
                | RF-07 · An order is paid once | Functional | PayOrder (use case), PaidOnce |
                | RNF-02 · Paying is quick | Non-functional | Answer first (decision) |
                """, """
                | PayOrder | Charges the order. | Payments | RF-07 |
                | SendReceipt |  | _Not designed yet_ |  |
                """, "## Out of scope\n\nRefunds.", "how it is known to be met", "Evidence (made outside modux)");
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
