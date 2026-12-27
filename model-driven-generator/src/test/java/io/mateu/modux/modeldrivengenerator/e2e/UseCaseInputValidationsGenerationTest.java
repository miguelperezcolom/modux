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
 * A use case's input validations hold wherever the command comes in, not only in its page: before,
 * {@code POST /v1/saludar} with {@code {"nombre":""}} answered 200. Now the command carries the
 * model's validations as jakarta annotations, the REST controller validates the body ({@code @Valid},
 * 400 field by field) and the use case validates every other call — MCP, gRPC, SOAP, async, another
 * use case — through Spring's method validation ({@code @Validated}, 400 too when it surfaces in REST).
 */
@SpringBootTest
class UseCaseInputValidationsGenerationTest {

    private static final Path MODEL = Path.of("src", "test", "resources", "stores", "use-case-input-validations.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void theCommandIsValidatedAtEveryEntry(@TempDir Path tmp) throws Exception {
        repository.loadFrom(MODEL.toAbsolutePath().toString());
        var output = tmp.resolve("out");
        generateCode.handle(new GenerateCodeCommand("hola", output.toString(), null, false));

        // the command: required text is not blank, required non-text is not null, plus the X-13 constraints
        var command = flat(read(output, "SaludarCommand.java"));
        assertThat(command).contains(
                "@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(min = 2, max = 20) String nombre",
                "@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Positive Integer edad");
        assertThat(command).contains(", String nota");

        // The form uses the command's scalar constraints, including NotEmpty on an integer.
        var page = flat(read(output, "SaludarPage.java"));
        assertThat(page).contains(
                "@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(min = 2, max = 20) String nombre",
                "@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Positive Integer edad",
                "if (this.edad == null)", "missing.add(\"edad\")",
                "this.nombre.isBlank()").doesNotContain("missing.add(\"nota\")");
        var formTest = flat(read(output, "SaludarUseCaseTest.java"));
        assertThat(formTest).contains("the_form_reports_missing_inputs_before_calling_the_use_case",
                "Missing required fields: nombre, edad", "verifyNoInteractions(operation)",
                "validateProperty(page, \"edad\")", "page::saludar");
        assertThat(read(output, "DespedirUseCaseTest.java")).doesNotContain("the_form_reports_missing_inputs");

        // REST validates the body; the use case validates whatever else calls it
        assertThat(flat(read(output, "SaludarController.java"))).contains("@jakarta.validation.Valid @RequestBody SaludarCommand command");
        var useCase = flat(read(output, "SaludarUseCase.java"));
        assertThat(useCase).contains("@org.springframework.validation.annotation.Validated", "handle(@jakarta.validation.Valid SaludarCommand command)");
        // nothing to validate: no proxy for it
        assertThat(read(output, "DespedirUseCase.java")).doesNotContain("@org.springframework.validation.annotation.Validated", "@jakarta.validation.Valid");

        // both failures answer 400 with the fields at fault
        var handler = read(output, "BusinessRuleExceptionHandler.java");
        assertThat(handler).contains("MethodArgumentNotValidException", "jakarta.validation.ConstraintViolationException", "HttpStatus.BAD_REQUEST");

        // a validator is on the classpath of the module, not by luck of a transitive dependency
        try (Stream<Path> walk = Files.walk(output)) {
            var modulePom = walk.filter(p -> p.endsWith(Path.of("saludos", "pom.xml"))).findFirst().orElseThrow();
            assertThat(Files.readString(modulePom)).contains("<artifactId>spring-boot-starter-validation</artifactId>");
        }
    }

    @Test
    void theFormReportsEachLabelOnceInTheProjectLocale(@TempDir Path temp) throws Exception {
        var model = Files.readString(MODEL)
                .replace("  outputPath:", "  defaultLocale: es-ES\n  outputPath:")
                .replace("name: \"nombre\", basicType:", "name: \"nombre\", label: 'Nombre \"completo\"', basicType:")
                .replace("{id: \"v-nombre\", type: NotEmpty}", "{id: required, type: NotNull}, {id: text, type: NotBlank}");
        repository.loadFrom(Files.writeString(temp.resolve("model.yaml"), model).toString());
        var output = temp.resolve("out");
        generateCode.handle(new GenerateCodeCommand("hola", output.toString(), null, true));
        assertThat(flat(read(output, "SaludarPage.java"))).containsOnlyOnce("missing.add(\"Nombre \\\"completo\\\"\")");
        assertThat(flat(read(output, "SaludarUseCaseTest.java"))).contains("Faltan datos obligatorios: Nombre \\\"completo\\\", edad");
    }

    private static String flat(String java) {
        return java.replaceAll("\\s+", " ").replace("( ", "(");
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            return Files.readString(walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(fileName + " was not generated")));
        }
    }
}
