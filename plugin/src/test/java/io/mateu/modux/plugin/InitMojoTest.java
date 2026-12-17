package io.mateu.modux.plugin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One command from an empty directory to a model that validates. */
class InitMojoTest {

    private static void set(Object target, String field, Object value) throws Exception {
        var f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    @Test
    void anEmptyDirectoryBecomesAProjectWhoseModelValidates(@TempDir Path dir) throws Exception {
        var init = new InitMojo();
        set(init, "name", "Biblioteca Municipal");
        set(init, "packageName", "es.ayto.biblioteca");
        set(init, "locale", "es");
        set(init, "dir", dir.toString());
        init.execute();

        assertTrue(Files.readString(dir.resolve("pom.xml")).contains("<artifactId>biblioteca-municipal</artifactId>"));
        assertTrue(Files.exists(dir.resolve("modux/model-driven-store-schema.json")));
        assertTrue(Files.readString(dir.resolve(".gitignore")).contains("generated/"));
        var model = ModuxModel.read(dir.resolve("modux"));
        assertEquals(1, model.data().projects().size());
        assertEquals("es.ayto.biblioteca", model.data().projects().get(0).packageName());

        var validate = new ValidateMojo();
        set(validate, "modelPath", dir.resolve("modux").toString());
        set(validate, "ignoredReferences", new java.util.ArrayList<String>());
        set(validate, "reportOnly", false);
        validate.execute();
    }

    @Test
    void whatExistsIsLeftAsItIs(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("pom.xml"), "<project>mine</project>");
        var init = new InitMojo();
        set(init, "name", "X");
        set(init, "packageName", "x");
        set(init, "locale", "en");
        set(init, "dir", dir.toString());
        init.execute();

        assertEquals("<project>mine</project>", Files.readString(dir.resolve("pom.xml")));
    }
}
