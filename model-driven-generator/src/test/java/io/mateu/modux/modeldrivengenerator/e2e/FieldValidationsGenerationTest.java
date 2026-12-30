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
 * X-13: every declared field validation (length, pattern, range, sign, digits, e-mail) becomes a
 * jakarta annotation on the forms and a check in the domain; a cross-field comparison of the model
 * becomes a domain check too; {@code Size(max)} sets the column's length.
 */
@SpringBootTest
class FieldValidationsGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/field-validations.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void validationsReachTheFormTheDomainAndTheColumn(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("shop", output.toString(), null, false));

        var viewModel = flat(read(output, "OfferViewModel.java"));
        assertThat(viewModel).contains(
                "@jakarta.validation.constraints.Size(max = 10)",
                "@jakarta.validation.constraints.Pattern(regexp = \"[A-Z0-9-]+\")",
                "@jakarta.validation.constraints.DecimalMin(\"0.01\")",
                "@jakarta.validation.constraints.Digits(integer = 7, fraction = 2)",
                "@jakarta.validation.constraints.Min(0)", "@jakarta.validation.constraints.Max(9999)",
                "@jakarta.validation.constraints.Email");

        var domain = flat(read(output, "Offer.java"));
        assertThat(domain).contains(
                "this.code != null && !this.code.isEmpty()",
                "if (!(this.code == null || this.code.isBlank() || this.code.length() <= 10))",
                "if (!(this.code == null || this.code.isBlank() || this.code.matches(\"[A-Z0-9-]+\")))",
                "this.price.compareTo(new java.math.BigDecimal(\"0.01\")) >= 0",
                "this.stock == null || this.stock <= 9999",
                "BusinessRuleException.invalid(\"code: at most 10 characters\")",
                "BusinessRuleException.invalid(\"The offer ends after it starts\")");

        assertThat(flat(read(output, "V1__baseline.sql"))).contains("col_code varchar(10)");
        assertThat(flat(read(output, "OfferEntity.java"))).contains("@Column(name = \"col_code\", length = 10)");

        // each of its rules has a test with a value it refuses, and one with what it accepts
        var test = flat(read(output, "OfferTest.java", "/src/test/"));
        assertThat(test).contains("void refuses_code_must_not_be_empty()", "void accepts_what_keeps_its_rules()", "void refuses_code_at_most_10_characters()", "\"XXXXXXXXXXX\"",
                "void refuses_code_does_not_have_the_expected_format()", "void refuses_stock_at_most_9999()", "void refuses_contact_is_not_an_e_mail_address()",
                "void refuses_the_offer_ends_after_it_starts()").doesNotContain("TODO");
        assertThat(flat(read(output, "CreateOfferUseCaseTest.java", "/src/test/"))).doesNotContain("new CreateOfferCommand(null");

        var page = flat(read(output, "QuotePage.java"));
        assertThat(page).contains("@jakarta.validation.constraints.Positive", "@jakarta.validation.constraints.Size(max = 20)",
                "@jakarta.validation.constraints.Pattern(regexp = \"(?s)(?:.{2,})?\", message = \"at least 2 characters\")");
    }

    /** A call without the id of what it reads is a bad request (400), not a failure of ours (500). */
    @Test
    void theIdOfWhatAUseCaseReadsIsRequiredWithoutADeclaredInput(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("shop", output.toString(), null, false));

        assertThat(flat(read(output, "WithdrawOfferCommand.java"))).contains("@jakarta.validation.constraints.NotNull Long id");
        assertThat(flat(read(output, "TidyUpCommand.java"))).contains("TidyUpCommand(Long id").doesNotContain("NotNull");
    }

    /** What the service itself answers is in the language of the project, as the messages of its rules are. */
    @Test
    void theAnswersOfTheServiceSpeakTheLanguageOfTheProject(@TempDir Path tmp) throws Exception {
        var english = tmp.resolve("en");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("shop", english.toString(), null, false));
        assertThat(read(english, "BusinessRuleExceptionHandler.java")).contains("\"It already exists\"").doesNotContain("Ya existe");

        var model = Files.writeString(tmp.resolve("store.yaml"), Files.readString(MODEL)
                .replace("  outputPath: \"out\"\n", "  outputPath: \"out\"\n  defaultLocale: \"es-ES\"\n"));
        repository.loadFrom(model.toString());
        generateCode.handle(new GenerateCodeCommand("shop", tmp.resolve("es").toString(), null, false));
        assertThat(read(tmp.resolve("es"), "BusinessRuleExceptionHandler.java"))
                .contains("\"Ya existe\"", "\"No se ha podido guardar\"", "Alguien lo ha cambiado", "\"Petición no válida\"")
                .doesNotContain("It already exists", "Invalid request");
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".").replace("< ", "<");
    }

    private static String read(Path output, String fileName) throws Exception {
        return read(output, fileName, "/src/main/");
    }

    private static String read(Path output, String fileName, String in) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().contains(in))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
