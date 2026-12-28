package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LostUpdateRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** How an aggregate is born, and a guard that cannot be generated ({@code stores/invoice-born.yaml}). */
@SpringBootTest
class InvoiceBornTest {

    static final Path MODEL = Path.of("src/test/resources/stores/invoice-born.yaml").toAbsolutePath();

    @Autowired GenerateCodeUseCase generateCode;
    @Autowired CommonFileRepository repository;
    @TempDir Path out;

    @AfterEach
    void back() {
        repository.loadFrom(MODEL.toString());
    }

    @Test
    void whatTheFactorySetsToAPlainValueIsHowItIsBorn() throws Exception {
        generate(Files.readString(MODEL));
        assertThat(java("IssueInvoiceUseCase.java")).contains("Invoice.of(command.total(),newBigDecimal(\"0\"),false,null)").doesNotContain("steps.");
        assertThat(java("Invoice.java")).containsSubsequence("this.paid.compareTo(this.total)>=0", "Status.SETTLED", "Status.OPEN");
    }

    @Test
    void aValueTheFactoryCannotWriteIsLeftToAHook() throws Exception {
        generate(Files.readString(MODEL).replace("fieldName: \"paid\", value: \"0\"", "fieldName: \"paid\", value: \"total\""));
        assertThat(java("IssueInvoiceUseCase.java")).contains("steps.").doesNotContain("Invoice.of(");
    }

    @Test
    void aGuardThatCannotBeGeneratedIsNotTakenAsAlwaysTrue() {
        assertThatThrownBy(() -> generate(Files.readString(MODEL).replace("paid >= total", "paid >= total + 1")))
                .hasMessageContaining("Invoice: the guard 'paid >= total + 1' of OPEN → SETTLED (pay)");
    }

    @Test
    void equalAmountsAreEqualWhateverTheirDecimals() throws Exception {
        generate(Files.readString(MODEL).replace("paid >= total", "paid == total"));
        assertThat(java("Invoice.java")).contains("(this.paid==null?this.total==null:this.total!=null&&this.paid.compareTo(this.total)==0)");
    }

    @Test
    void addingToWhatWasReadWithoutAVersionIsWarned() throws Exception {
        generate(Files.readString(MODEL));
        assertThat(LostUpdateRules.check(repository.allElements())).singleElement().extracting(LintFinding::message).asString().contains("«pay»");
        generate(Files.readString(MODEL).replace("  modelId: \"model-invoice\"\n", "  modelId: \"model-invoice\"\n  optimisticLockingEnabled: true\n"));
        assertThat(LostUpdateRules.check(repository.allElements())).isEmpty();
    }

    @Test
    void whoRunsItAndWhenAreTheSystemsToSay() throws Exception {
        generate(Files.readString(MODEL).replace("exposedAsRest: true", "exposedAsRest: true\n  exposedAsUi: true")
                .replace("name: \"total\", basicType: true, type: \"money\"}]}", """
                name: "total", basicType: true, type: "money"},
                    {id: "f-by", name: "issuedBy", basicType: true, type: "string", systemValue: "CURRENT_USER", validations: [{id: "v", type: "NotNull"}]},
                    {id: "f-who", name: "issuedByName", basicType: true, type: "string", systemValue: "CURRENT_USER_NAME"},
                    {id: "f-on", name: "issuedOn", basicType: true, type: "date", systemValue: "TODAY"}]}"""));
        assertThat(java("IssueInvoiceUseCase.java")).contains("IssueInvoiceCommandgiven)",
                "varcommand=newIssueInvoiceCommand(given.total(),currentUser.username(),currentUser.displayName(),com.example.billing.billing.domain.shared.BusinessDate.today());");
        assertThat(java("IssueInvoiceCommand.java")).doesNotContain("@jakarta");
        assertThat(java("IssueInvoicePage.java")).contains("newIssueInvoiceCommand(total,null,null,null)").doesNotContain("StringissuedBy", "LocalDateissuedOn");
    }

    @Test
    void noTestIsWrittenThatItsOwnRulesWouldFail() throws Exception {
        generate(Files.readString(MODEL));
        assertThat(generated("CreateInvoiceUseCaseTest.java")).isTrue();
        generate(Files.readString(MODEL).replace("name: \"total\", basicType: true, type: \"money\"}\n", "name: \"total\", basicType: true, type: \"money\", validations: [{id: \"v\", type: \"NotNull\"}]}\n")
                .replace("dbMigrationTool: Flyway,", "dbMigrationTool: Flyway, money: {defaultCurrency: \"EUR\"},"));
        assertThat(generated("CreateInvoiceUseCaseTest.java")).isFalse();
    }

    private boolean generated(String name) throws Exception {
        try (var walk = Files.walk(out)) {
            return walk.anyMatch(p -> p.endsWith(name));
        }
    }

    @Test
    void whatOnlyUseCasesCreateIsNeitherTypedNorDeleted() throws Exception {
        var withScreen = Files.readString(MODEL) + """
                uiAdapters:
                - {id: "ui", name: "Office", title: "Office", serviceId: "svc-billing", path: "/office", appType: "APP", menuItems: [{id: "m", label: "Invoices", aggregateId: "invoice"}]}
                """;
        generate(withScreen);
        assertThat(java("InvoiceCrudOrchestrator.java")).doesNotContain("canCreate()", "canDelete()");
        generate(withScreen.replace("  modelId: \"model-invoice\"\n", "  modelId: \"model-invoice\"\n  creatable: false\n  deletable: false\n"));
        assertThat(java("InvoiceCrudOrchestrator.java")).contains("canCreate(){returnfalse;}", "canDelete(){returnfalse;}");
        assertThat(java("CreateInvoiceUseCase.java")).contains("BusinessRuleException.forbidden(").doesNotContain("repository.save(");
        assertThat(java("DeleteInvoiceUseCase.java")).contains("BusinessRuleException.forbidden(").doesNotContain("repository.deleteAllById(");
        assertThat(java("IssueInvoiceUseCase.java")).contains("Invoice.of(");
    }

    private void generate(String model) throws Exception {
        var file = Files.writeString(out.resolve("model.yaml"), model);
        repository.loadFrom(file.toString());
        generateCode.handle(new GenerateCodeCommand("billing", out.resolve("code").toString(), null, false));
    }

    private String java(String name) throws Exception {
        try (var walk = Files.walk(out)) {
            var file = walk.filter(p -> p.endsWith(name) && p.toString().contains("/src/main/")).findFirst().orElseThrow();
            return Files.readString(file).replaceAll("\\s+", "").replace("newjava.math.BigDecimal", "newBigDecimal");
        }
    }
}
