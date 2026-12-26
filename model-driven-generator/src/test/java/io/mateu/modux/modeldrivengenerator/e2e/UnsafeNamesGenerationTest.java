package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Names that are not identifiers are refused: generation stops before writing anything, and nothing
 * lands outside the output folder.
 */
@SpringBootTest
class UnsafeNamesGenerationTest {

    static {
        System.setProperty("modux.model-file",
                new java.io.File("src/test/resources/examples/api-only-store.yaml").getAbsolutePath());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    private Path storeNamed(Path dir, String name) throws Exception {
        var yaml = Files.readString(Path.of("src/test/resources/examples/unsafe-names-store.yaml"))
                .replace("__NAME__", yamlEscaped(name));
        var store = dir.resolve("store.yaml");
        Files.writeString(store, yaml);
        return store;
    }

    /** The text inside a double-quoted YAML scalar, control and separator characters as escapes. */
    private static String yamlEscaped(String text) {
        var out = new StringBuilder();
        text.chars().forEach(c -> {
            if (c == '\\' || c == '"') out.append('\\').append((char) c);
            else if (c < 0x20 || c == 0x2028 || c == 0x2029) out.append(String.format("\\u%04x", c));
            else out.append((char) c);
        });
        return out.toString();
    }

    @ParameterizedTest
    @ValueSource(strings = {"../../Outside", "a/b", "..\\..\\Outside", "Li\"bro", "Li*/bro", "Li${x}bro", "Li<b>bro",
            "Li;bro", "Li`bro", "Li\u0007bro", "Li\u2028bro"})
    void a_model_with_a_name_that_is_not_an_identifier_is_not_generated(String name) throws Exception {
        var sandbox = Files.createTempDirectory("modux-unsafe-names");
        var output = Files.createDirectories(sandbox.resolve("a/b/out"));
        repository.loadFrom(storeNamed(sandbox, name).toString());

        assertThatThrownBy(() -> generateCodeUseCase.handle(new GenerateCodeCommand("biblioteca", output.toString(), null, true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be generated");

        try (var files = Files.walk(sandbox)) {
            // only the store (and the schema the store writes beside it): nothing generated, inside or outside
            assertThat(files.filter(Files::isRegularFile).map(sandbox::relativize).map(Path::toString))
                    .containsExactlyInAnyOrder("store.yaml", "model-driven-store-schema.json");
        }
    }

    @Test
    void a_manifest_entry_outside_the_output_folder_is_never_deleted() throws Exception {
        var sandbox = Files.createTempDirectory("modux-unsafe-manifest");
        var output = Files.createDirectories(sandbox.resolve("out"));
        var neighbour = Files.writeString(sandbox.resolve("neighbour.txt"), "keep me");
        Files.createDirectories(output.resolve(".modux"));
        var hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(neighbour)));
        Files.writeString(output.resolve(".modux/generated-manifest.json"),
                new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of("../neighbour.txt", hash)));
        repository.loadFrom(storeNamed(sandbox, "Libro").toString());

        generateCodeUseCase.handle(new GenerateCodeCommand("biblioteca", output.toString(), null, true));

        assertThat(neighbour).exists().hasContent("keep me");
        assertThat(output.resolve("README.md")).exists();
    }

    @ParameterizedTest
    @ValueSource(strings = {"isbn\"); x(\"", "isbn()", "isbn.x", "is bn*/"})
    void a_field_whose_name_is_not_an_identifier_is_not_generated(String field) throws Exception {
        var sandbox = Files.createTempDirectory("modux-unsafe-fields");
        var store = storeNamed(sandbox, "Libro");
        Files.writeString(store, Files.readString(store).replace("name: \"isbn\"",
                "name: \"" + yamlEscaped(field) + "\""));
        repository.loadFrom(store.toString());

        assertThatThrownBy(() -> generateCodeUseCase.handle(new GenerateCodeCommand("biblioteca",
                sandbox.resolve("out").toString(), null, true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be generated");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://x\n  evil: true", "http://x\" y", "http://x ${HOME}", "http://x;rm", "http://x#c"})
    void a_configuration_value_that_is_not_one_token_is_not_generated(String url) throws Exception {
        var sandbox = Files.createTempDirectory("modux-unsafe-values");
        var store = storeNamed(sandbox, "Libro");
        Files.writeString(store, Files.readString(store) + "externalSystems:\n- id: \"ext\"\n  name: \"Legado\"\n  baseUrl: \""
                + yamlEscaped(url) + "\"\n");
        repository.loadFrom(store.toString());

        assertThatThrownBy(() -> generateCodeUseCase.handle(new GenerateCodeCommand("biblioteca",
                sandbox.resolve("out").toString(), null, true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be generated");
    }

    @Test
    void readable_names_with_spaces_accents_and_parentheses_still_generate() throws Exception {
        var sandbox = Files.createTempDirectory("modux-readable-names");
        repository.loadFrom(storeNamed(sandbox, "Libro antiguo").toString());

        generateCodeUseCase.handle(new GenerateCodeCommand("biblioteca", sandbox.resolve("out").toString(), null, true));

        assertThat(sandbox.resolve("out/README.md")).exists();
    }
}
