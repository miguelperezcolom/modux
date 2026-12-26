package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The editor draws a field for everything this schema has, so its copy must be this schema. After
 * changing the model, refresh it with {@code -Deditor.schema.update=true}.
 */
class EditorSchemaTest {

    private static final Path COPY = Path.of("..", "editor", "src", "store", "model-schema.json");

    @Test
    void the_editor_has_the_schema_of_the_model() throws Exception {
        var mapper = new ObjectMapper();
        var schema = new ModelJsonSchemaGenerator().fullSchema();
        if (Boolean.getBoolean("editor.schema.update")) {
            Files.writeString(COPY, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(schema) + "\n");
        }
        assertEquals(schema, mapper.readTree(COPY.toFile()),
                "editor/src/store/model-schema.json is out of date: run this test with -Deditor.schema.update=true");
    }
}
