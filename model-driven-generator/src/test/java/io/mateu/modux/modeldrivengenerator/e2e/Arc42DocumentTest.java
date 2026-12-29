package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.GenerateHlaUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The architecture document of a whole system: what the model says, inside the words of whoever writes the template. */
@SpringBootTest
class Arc42DocumentTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateHlaUseCase documents;
    @TempDir Path tmp;

    private static final String MODEL = """
            projects:
            - {id: shop, name: Shop, packageName: com.acme.shop, objective: Sell on the web.}
            systems:
            - {id: store, name: Store, description: Where people buy.}
            - {id: web, name: Web, parentSystemId: store}
            roles:
            - {id: buyer, name: Buyer, description: Whoever buys.}
            - {id: clerk, name: 'Clerk "B"'}
            externalSystems:
            - {id: bank, name: Bank, protocol: REST, direction: OUTBOUND, owner: The bank}
            - {id: erp, name: ERP, protocol: FILE, direction: INBOUND}
            archimateRelations:
            - {id: r1, sourceId: buyer, targetId: web, type: association, label: uses}
            functionalAnalyses:
            - {id: af, name: Order payments, objective: Charge., requirementIds: [once, fast]}
            requirements:
            - {id: once, code: RF-07, name: An order is paid once, resolvedByIds: [order]}
            - {id: fast, code: RNF-02, name: Paying is quick, kind: NON_FUNCTIONAL, category: Performance, criterion: 500 ms}
            - {id: loose, name: Nobody gathers it}
            hlas:
            - {id: hla, name: Payment, summary: Paying is synchronous., constraints: No card data here., risks: The bank is slow.}
            services:
            - {id: api, name: shop-api}
            - {id: old, name: old-api, state: DEPRECATED}
            boundedContexts:
            - {id: bc, name: Payments, description: Takes the money., aggregateIds: [order], useCaseIds: [pay]}
            - {id: next, name: Loyalty, description: Points., state: FUTURE}
            aggregates:
            - {id: order, name: Order}
            useCases:
            - {id: pay, name: PayOrder, exposedAsRest: true, scenarios: [{id: s, name: Twice, text: a, requirementIds: [once]}]}
            workflows:
            - id: review
              name: Review
              triggerEvent: OrderPlaced
              steps:
              - {id: ask, name: Ask, roleId: clerk, deadline: PT4H, timeoutStepId: late}
              - {id: ok, name: Charge, targetUseCaseId: pay, dependsOnStepIds: [ask]}
              - {id: late, name: Cancel, targetUseCaseId: pay}
            decisions:
            - {id: adr, name: Answer first, decision: The receipt goes later., status: ACCEPTED}
            - {id: open, name: Which bank, decision: To be seen., status: PROPOSED}
            """;

    private List<Path> write(String model) throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), model).toString());
        return documents.writeArc42(tmp.resolve("docs/arc42"), Map.of("pay/s", ScenarioOutcome.PASSES));
    }

    private String document() throws Exception {
        return Files.readString(tmp.resolve("docs/arc42/architecture.md"));
    }

    @Test
    void theModelSpeaksInTheTwelveChapters() throws Exception {
        assertThat(write(MODEL)).extracting(f -> f.getFileName().toString()).containsExactly("template.md", "architecture.md");
        var document = document();
        assertThat(document.lines().filter(l -> l.startsWith("## "))).hasSize(12).first().isEqualTo("## 1. Introduction and goals");
        assertThat(document).doesNotContain("{{").contains("Sell on the web.", """
                | **Order payments** | Charge. | 2 | 1 unresolved, 1 proven |
                | _In no analysis_ | — | 1 | 1 unresolved |
                """, "- **Performance**: Paying is quick — 500 ms", "| **Buyer** | Whoever buys. |", "No card data here.", "- `java-spring-boot`: old-api, shop-api", """
                ```mermaid
                flowchart LR
                  n0["Store"]
                  n1(["Buyer"])
                  n2(["Clerk #quot;B#quot;"])
                  n3[["Bank"]]
                  n4[["ERP"]]
                  n1 -->|"uses"| n0
                  n2 --> n0
                  n0 --> n3
                  n4 --> n0
                ```
                """, "Paying is synchronous.", "### Payments\n", "| PayOrder | POST /v1/payorder | — | — |", """
                It starts when OrderPlaced happens.

                ```mermaid
                flowchart LR
                  n0["Ask"]
                  n1["Charge"]
                  n2["Cancel"]
                  n0 -.->|"after PT4H"| n2
                  n0 --> n1
                ```

                | Step | Who or what does it | To undo it |
                |---|---|---|
                | Ask | Clerk "B" (role) | — |
                | Charge | PayOrder (use case) | — |
                """, "**Answer first**", "| Performance | RNF-02 · Paying is quick | 500 ms | — | **Unresolved** |",
                "The bank is slow.\n\nDecisions still to be taken:\n\n1. **Which bank**", "### Deprecated\n\n- **old-api**", "### Planned\n\n- **Loyalty**",
                "| **Buyer** | role | Whoever buys. |", "_Without a description in the model: Order._",
                "_The model does not say it yet. It comes from: environments in `deployments`._");
        // what is not there yet is only in its own list
        assertThat(document.split("Loyalty", -1)).hasSize(2);
        assertThat(repository.allElements()).anyMatch(e -> e.toString().contains("Loyalty"));
    }

    @Test
    void theTemplateIsOfWhoeverWritesIt() throws Exception {
        write(MODEL);
        var template = tmp.resolve("docs/arc42/template.md");
        Files.createDirectories(tmp.resolve("views"));
        Files.writeString(tmp.resolve("views/pay.modux-view.yaml"), "viewId: pay\nname: Paying\nmemberIds: [order]\ngeometry: {nodes: {}}\n");
        Files.writeString(tmp.resolve("views/pay.modux-view.svg"), "<svg xmlns=\"http://www.w3.org/2000/svg\" data-shows='{\"order\":\"Order\"}'/>");
        Files.writeString(template, "# Ours\n\nWe pay $1 \\ month.\n\n{{ modux:goals }}\n\n{{view:views/pay.modux-view.yaml}}\n\n{{view:views/gone.modux-view.yaml}}\n");
        assertThat(write(MODEL)).extracting(f -> f.getFileName().toString()).containsExactly("architecture.md");
        assertThat(document()).endsWith("""
                # Ours

                We pay $1 \\ month.

                Sell on the web.

                ![Paying](../../views/pay.modux-view.svg)

                **This view is not in the project**: `views/gone.modux-view.yaml`
                """);
        assertThat(Files.readString(template)).startsWith("# Ours");

        var before = document();
        Files.writeString(template, "{{modux:goal}}");
        assertThatThrownBy(() -> write(MODEL)).hasMessageContaining("{{modux:goal}}").hasMessageContaining("{{modux:goals}}");
        assertThat(document()).isEqualTo(before);
    }

    @Test
    void theGeneratedSystemIsDrawnWhenItIsThere() throws Exception {
        var system = Files.createDirectories(tmp.resolve("system/docs")).getParent();
        Files.writeString(system.resolve("docs/architecture.md"), "# Shop\n\n## Containers\n\nTHE CONTAINERS\n\n## Environments\n\n### PROD\n\nTHE CLUSTER\n");
        write(MODEL);
        documents.writeArc42(tmp.resolve("docs/arc42"), Map.of(), system);
        var document = document();
        assertThat(document.substring(document.indexOf("## 5."), document.indexOf("## 6."))).contains("THE CONTAINERS\n\n", "### Payments").doesNotContain("THE CLUSTER");
        assertThat(document.substring(document.indexOf("## 7."), document.indexOf("## 8."))).contains("### PROD\n\nTHE CLUSTER");
        // and without it, the rest is as it was
        documents.writeArc42(tmp.resolve("docs/arc42"), Map.of(), tmp.resolve("nowhere"));
        assertThat(document()).contains("### Payments").doesNotContain("THE CONTAINERS");
    }

    @Test
    void anEmptyModelSaysWhatIsMissingInTheLanguageOfTheProject() throws Exception {
        write("projects:\n- {id: p, name: Tienda, packageName: com.acme, defaultLocale: es}\n");
        assertThat(document()).contains("# Tienda — Arquitectura", "_El modelo todavía no lo dice. Sale de: `objective` del proyecto._",
                "## 12. Glosario\n\n_El modelo todavía no lo dice").doesNotContain("```mermaid", "null");
    }
}
