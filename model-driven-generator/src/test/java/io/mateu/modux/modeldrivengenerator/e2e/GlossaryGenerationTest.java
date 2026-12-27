package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code docs/glossary.md}: the words of each bounded context, with the descriptions of the model as definitions. */
@SpringBootTest
class GlossaryGenerationTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @TempDir Path tmp;

    private static final String MODEL = """
            projects:
            - {id: shop, name: Shop, packageName: com.acme.shop, serviceIds: [svc-shop]}
            services:
            - id: svc-shop
              name: shop
              port: 8080
              modules:
              - {id: mod-sales, name: sales, boundedContextId: bc-sales}
              - {id: mod-support, name: support, boundedContextId: bc-support}
            boundedContexts:
            - {id: bc-support, name: Support, aggregateIds: [agg-ticket], entityIds: [ent-customer-support]}
            - id: bc-sales
              name: Sales
              description: Everything up to the payment.
              aggregateIds: [agg-order]
              entityIds: [ent-customer-sales]
              domainEventIds: [ev-placed]
            aggregates:
            - id: agg-order
              name: Order
              description: |
                What somebody asked for,
                priced | and dated.
              modelId: m-order
              operations:
              - {id: op-cancel, name: cancel, description: Give it up before it is paid.}
              - {id: op-touch, name: touch}
            - {id: agg-ticket, name: Ticket, modelId: m-ticket}
            entities:
            - {id: ent-customer-sales, name: Customer, description: Who pays., modelId: m-customer}
            - {id: ent-customer-support, name: customer, description: Who asks for help., modelId: m-customer}
            - {id: ent-line, name: Line, parentAggregateId: agg-order, isCollection: true, modelId: m-customer}
            domainEvents:
            - {id: ev-placed, name: OrderPlaced, modelId: m-order}
            enums:
            - {id: enum-status, name: OrderStatus, values: [{id: v1, name: OPEN}, {id: v2, name: PAID}]}
            models:
            - id: m-order
              name: OrderModel
              fields:
              - {id: f1, name: id, basicType: true, type: string}
              - {id: f2, name: status, isEnum: true, enumId: enum-status}
            - {id: m-ticket, name: TicketModel, fields: [{id: f3, name: id, basicType: true, type: string}]}
            - {id: m-customer, name: CustomerModel, fields: [{id: f4, name: id, basicType: true, type: string}]}
            """;

    private String glossary() throws Exception {
        var model = Files.writeString(tmp.resolve("model.yaml"), MODEL);
        repository.loadFrom(model.toString());
        var out = tmp.resolve("out");
        generateCode.handle(new GenerateCodeCommand("shop", out.toString(), null, false));
        return Files.readString(out.resolve("docs/glossary.md"));
    }

    @Test
    void eachContextHasItsWordsAndTheGapsShow() throws Exception {
        assertThat(glossary()).contains("""
                ## Sales

                Everything up to the payment.

                | Term | What it is | Definition |
                |---|---|---|
                | cancel | Operation of Order | Give it up before it is paid. |
                | Customer | Entity | Who pays. |
                | Line | Entity | _Not defined_ |
                | Order | Aggregate | What somebody asked for, priced \\| and dated. |
                | OrderPlaced | Domain event | _Not defined_ |
                | OrderStatus | Enumeration | One of: OPEN, PAID |

                2 of 6 without a definition.

                ## Support
                """);
    }

    @Test
    void aWordOfTwoContextsIsShownSideBySide() throws Exception {
        assertThat(glossary()).contains("""
                ## The same word in several contexts

                | Term | Context | What it is | Definition |
                |---|---|---|---|
                | Customer | Sales | Entity | Who pays. |
                | customer | Support | Entity | Who asks for help. |

                """);
    }
}
