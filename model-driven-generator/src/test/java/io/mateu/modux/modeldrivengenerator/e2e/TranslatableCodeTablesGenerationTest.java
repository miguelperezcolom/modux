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
 * X-20: a translatable code table keeps its translations as child rows edited in the code's form,
 * and its list of values answers in the caller's language; a plain one is unchanged.
 */
@SpringBootTest
class TranslatableCodeTablesGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/translatable-code-tables.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void translatableDescriptionsAnswerInTheCallersLanguage(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("library", output.toString(), null, false));

        assertThat(read(output, "V1__baseline.sql")).contains("CREATE TABLE IF NOT EXISTS genre_translation");
        assertThat(flat(read(output, "GenreEntity.java"))).contains("java.util.List<GenreTranslationEntity> translations");
        assertThat(flat(read(output, "GenreViewModel.java"))).contains("@Stereotype(FieldStereotype.grid)", "translations = new ArrayList<>()");

        var lov = flat(read(output, "CatalogueLovController.java"));
        assertThat(lov).contains(
                "@RequestHeader(value = \"Accept-Language\", required = false) String acceptLanguage",
                "var languages = languages(locale != null && !locale.isBlank() ? locale : acceptLanguage);",
                "translated(e.getDescription(), e.getTranslations(), languages,",
                "java.util.Locale.LanguageRange.parse(asked)",
                "@org.springframework.transaction.annotation.Transactional(readOnly = true)");
        // the shelves are not translatable: their description as it is
        assertThat(lov).contains("ResponseEntity.ok(shelfRows.findLov().stream().map(e -> new LovItem(e.getCode(), e.getDescription())).toList());");
        assertThat(read(output, "ShelfEntity.java")).doesNotContain("Translation");
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".");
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
