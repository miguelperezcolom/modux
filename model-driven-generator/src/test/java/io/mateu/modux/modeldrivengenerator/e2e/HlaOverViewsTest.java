package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.GenerateHlaUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** An HLA is told over views already drawn: what they show, how it answers its analysis, and nothing else of the model. */
@SpringBootTest
class HlaOverViewsTest {

    @Autowired CommonFileRepository repository;
    @Autowired ModelLintService lint;
    @Autowired GenerateHlaUseCase hla;
    @TempDir Path tmp;

    private static final String MODEL = """
            projects:
            - {id: shop, name: Shop, packageName: com.acme.shop, objective: Sell.}
            functionalAnalyses:
            - {id: af, name: Order payments, objective: Charge on the web., requirementIds: [once, fast, stock, receipt]}
            requirements:
            - {id: once, code: RF-07, name: An order is paid once, resolvedByIds: [inv]}
            - {id: fast, code: RNF-02, name: Paying is quick, kind: NON_FUNCTIONAL, criterion: 500 ms, resolvedByIds: [adr]}
            - {id: stock, code: RF-08, name: Stock is kept, resolvedByIds: [uc-reserve]}
            - {id: receipt, code: RF-09, name: There is a receipt}
            hlas:
            - id: hla
              name: Payment with a gateway
              summary: Paying is synchronous.
              analysisIds: [af]
              views: [{view: views/pay.modux-view.yaml, comment: The happy path.}%s]
              decisionIds: [adr]
            aggregates:
            - {id: order, name: Order, invariants: [{id: inv, name: PaidOnce}]}
            - {id: refund, name: Refund}
            - {id: item, name: Item}
            useCases:
            - {id: uc-pay, name: PayOrder, description: Charges the order., scenarios: [{id: s, name: Twice, text: a, requirementIds: [once]}]}
            - {id: uc-reserve, name: ReserveStock}
            decisions:
            - {id: adr, name: Answer first, decision: The receipt goes later., status: ACCEPTED}
            - {id: other, name: Unrelated, status: PROPOSED}
            boundedContexts:
            - {id: bc, name: Payments, aggregateIds: [order, refund], useCaseIds: [uc-pay]}
            - {id: stock-bc, name: Stock, aggregateIds: [item], useCaseIds: [uc-reserve], decisionIds: [adr]}
            """;

    private void load(String moreViews) throws Exception {
        Files.createDirectories(tmp.resolve("views"));
        Files.writeString(tmp.resolve("views/pay.modux-view.yaml"), "viewId: pay\nname: Paying\nmemberIds: [uc-pay, order, gone]\ngeometry: {nodes: {}}\n");
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), MODEL.formatted(moreViews)).toString());
    }

    private String document(Map<String, ScenarioOutcome> outcomes) throws Exception {
        var files = hla.writeEach(tmp.resolve("docs/hla"), outcomes);
        assertThat(files).extracting(f -> f.getFileName().toString()).containsExactly("payment-with-a-gateway.md");
        return Files.readString(files.getFirst());
    }

    @Test
    void theDocumentTellsItsViewsAndHowEachRequirementIsResolved() throws Exception {
        load("");
        assertThat(document(Map.of("uc-pay/s", ScenarioOutcome.PASSES))).contains("""
                ## 1. Summary

                Paying is synchronous.

                - It answers **Order payments**: Charge on the web.

                ## 2. Views

                ### Paying

                The happy path.

                _No image: open the view in the editor and save it._

                [views/pay.modux-view.yaml](../../views/pay.modux-view.yaml)

                It shows: PayOrder (use case), Order (aggregate).

                ## 3. How each requirement is resolved

                | Requirement | State | What resolves it in this design |
                |---|---|---|
                | RF-09 · There is a receipt | **Unresolved** | — |
                | RF-08 · Stock is kept | Designed | **Not in these views**: ReserveStock (use case) |
                | RNF-02 · Paying is quick | Designed | Answer first (decision) |
                | RF-07 · An order is paid once | Proven | PaidOnce, PayOrder (use case) |
                """, "## 4. Decisions", "Answer first", "Payments");
    }

    @Test
    void theImageOfAViewIsShownAndSaysWhenTheModelHasChangedSince() throws Exception {
        load("");
        var image = tmp.resolve("views/pay.modux-view.svg");
        Files.writeString(image, "<svg xmlns=\"http://www.w3.org/2000/svg\" data-shows='{\"uc-pay\":\"PayOrder\",\"order\":\"Order\"}'/>");
        assertThat(document(Map.of())).contains("![Paying](../../views/pay.modux-view.svg)").doesNotContain("No image", "has changed since");
        for (var old : java.util.List.of("{\"uc-pay\":\"PayOrder\",\"order\":\"Purchase\"}", "{\"uc-pay\":\"PayOrder\"}", "not json")) {
            Files.writeString(image, "<svg xmlns=\"http://www.w3.org/2000/svg\" data-shows='" + old + "'/>");
            assertThat(document(Map.of())).contains("![Paying]", "The model has changed since this image");
        }
    }

    @Test
    void itTellsOnlyWhatItsViewsShow() throws Exception {
        load("");
        assertThat(document(Map.of()).split("## 4\\. Decisions")[1]).contains("**Order**", "PayOrder")
                .doesNotContain("Refund", "Stock", "Item", "Unrelated", "None of them leaves", "No aggregates");
    }

    @Test
    void theLintSaysWhatItDoesNotExplainAndTheViewsThatAreGone() throws Exception {
        load("");
        assertThat(lint.lint()).filteredOn(f -> f.ruleId().contains("hla")).extracting(LintFinding::ruleId, LintFinding::elementId)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("requirement-not-in-hla", "stock"));
        load(", {view: ../views/pay.modux-view.yaml}, {view: views/gone.modux-view.yaml}");
        assertThat(lint.lint()).filteredOn(f -> f.ruleId().contains("hla")).extracting(LintFinding::ruleId).containsExactly("hla-view-missing", "hla-view-missing");
        assertThat(document(Map.of())).contains("This view is not in the project.");
        assertThat(lint.lint()).filteredOn(f -> "referential-integrity".equals(f.ruleId())).isEmpty();
    }

    @Test
    void withoutHlasThereIsNothingToWrite() throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), "projects:\n- {id: shop, name: Shop, packageName: com.acme.shop}\n").toString());
        assertThat(hla.writeEach(tmp.resolve("docs/hla"), Map.of())).isEmpty();
        assertThat(tmp.resolve("docs/hla")).doesNotExist();
    }
}
