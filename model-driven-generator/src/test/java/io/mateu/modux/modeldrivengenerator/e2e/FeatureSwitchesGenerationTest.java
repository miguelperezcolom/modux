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
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * X-06: feature switches get a settings table with its screen, a resolver by level (user → unit →
 * group → global → default), {@code feature('key')} in rules, and fields shown or required by them
 * on the form and in the domain.
 */
@SpringBootTest
class FeatureSwitchesGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/feature-switches.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void switchesReachRulesFormsAndASettingsScreen(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("library", output.toString(), null, false));

        var loan = flat(read(output, "Loan.java"));
        assertThat(loan).contains(
                "com.example.library.lending.domain.shared.Features.integer(\"maxLoanDays\")",
                "if (!(com.example.library.lending.domain.shared.Features.on(\"renewals\")))",
                "!(com.example.library.lending.domain.shared.Features.on(\"deposits\")) || !(this.deposit == null)",
                "BusinessRuleException.invalid(\"deposit: required\")");

        var form = flat(read(output, "LoanViewModel.java"));
        assertThat(form).contains("implements Identifiable, io.mateu.uidl.interfaces.RuleSupplier",
                "featureRule(\"deposit\", io.mateu.uidl.data.RuleFieldAttribute.hidden, !(com.example.library.lending.domain.shared.Features.on(\"deposits\")))",
                "featureRule(\"deposit\", io.mateu.uidl.data.RuleFieldAttribute.required, com.example.library.lending.domain.shared.Features.on(\"deposits\"))",
                "java.util.Objects.equals(com.example.library.lending.domain.shared.Features.text(\"checkoutMode\"), \"KIOSK\")");

        assertThat(flat(read(output, "Features.java"))).contains("Map.entry(\"maxLoanDays\", \"21\")");
        var settings = flat(read(output, "LendingFeatureSettings.java"));
        assertThat(settings).contains("Map.entry(\"maxLoanDays\", List.of(\"UNIT\", \"GLOBAL\"))",
                "Map.entry(\"checkoutMode\", Set.of(\"DESK\", \"KIOSK\"))",
                "from lending_feature_setting where col_feature = ?",
                "scopes.current()", "modux.features.group.");

        // the settings table and its screen, not split by scope
        assertThat(flat(read(output, "V1__baseline.sql"))).contains("CREATE TABLE IF NOT EXISTS lending_feature_setting");
        read(output, "FeatureSettingCrudOrchestrator.java");
        assertThat(flat(read(output, "FeatureSettingDBRepository.java"))).doesNotContain("FeatureSettingAccess");
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".").replace("< ", "<");
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().contains("/src/main/"))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
