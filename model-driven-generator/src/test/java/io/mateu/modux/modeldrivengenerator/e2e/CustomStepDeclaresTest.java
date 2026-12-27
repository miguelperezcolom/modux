package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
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

/** A Custom step says what its code publishes, reads and changes: whoever writes the hook reads it there. */
@SpringBootTest
class CustomStepDeclaresTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @Autowired ModelLintService lint;
    @TempDir Path tmp;

    private static final String MODEL = """
            projects:
            - {id: lib, name: Lib, packageName: com.acme.lib, serviceIds: [svc]}
            services:
            - {id: svc, name: Loans, port: 8099, moduleIds: [mod]}
            modules:
            - {id: mod, name: Loans, boundedContextId: loans, main: true}
            boundedContexts:
            - {id: loans, name: Loans, aggregateIds: [loan], useCaseIds: [find], domainEventIds: [late]}
            models:
            - {id: m-loan, name: LoanModel, fields: [{id: f1, name: book, basicType: true, type: string}]}
            aggregates:
            - {id: loan, name: Loan, modelId: m-loan, persistenceType: JPA}
            domainEvents:
            - {id: late, name: LoanLate, modelId: m-loan, topicName: loans.late.v1, publishAsIntegrationEvent: true}
            useCases:
            - id: find
              name: FindLateLoans
              steps:
              - {id: s, name: find, type: Custom, intent: Marks the loans that are late., publishesEventIds: [late], changesAggregateIds: [%s]}
            """;

    private void load(String changes) throws Exception {
        var file = tmp.resolve("model.yaml");
        Files.writeString(file, MODEL.formatted(changes));
        repository.loadFrom(file.toString());
    }

    @Test
    void theHookSaysWhatTheModelDeclares() throws Exception {
        load("loan");
        generateCode.handle(new GenerateCodeCommand("lib", tmp.resolve("out").toString(), null, false));

        assertThat(read("FindLateLoansSteps.java")).contains("Marks the loans that are late.", "<li>Publishes: LoanLate.", "<li>Changes: Loan.");
        assertThat(read("DefaultFindLateLoansSteps.java")).contains("// Publishes: LoanLate.", "// Changes: Loan.");
        assertThat(read("LoanLatePublisher.java")).isNotEmpty();
    }

    @Test
    void whatItChangesIsAnAggregate() throws Exception {
        load("late");
        assertThat(lint.lint()).anySatisfy(f -> {
            assertThat(f.ruleId()).isEqualTo("typed-reference");
            assertThat(f.message()).contains("changesAggregateIds", "'late'");
        });
    }

    private String read(String name) throws Exception {
        try (var files = Files.walk(tmp.resolve("out"))) {
            return Files.readString(files.filter(p -> p.getFileName().toString().equals(name)).findFirst().orElseThrow());
        }
    }
}
