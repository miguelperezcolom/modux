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
        assertTrue(Files.readString(dir.resolve(".gitignore")).contains("generated/*"));
        assertTrue(Files.readString(dir.resolve("views/main.modux-view.yaml")).contains("viewId: main"));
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

    /** Git ignores the generated code but sees the custom zone (hand-written) and the model. */
    @Test
    void gitIgnoresTheGeneratedCodeButNotTheCustomZone(@TempDir Path dir) throws Exception {
        var init = new InitMojo();
        set(init, "name", "Hola");
        set(init, "packageName", "com.ejemplo.hola");
        set(init, "locale", "es");
        set(init, "dir", dir.toString());
        init.execute();
        // what mvn modux:generate leaves under generated/ (outputPath of the project)
        var files = java.util.List.of(
                "generated/README.md",
                "generated/docker-compose.yml",
                "generated/terraform/main.tf",
                "generated/hola/pom.xml",
                "generated/hola/saludos/src/main/java/com/ejemplo/hola/saludos/SaludarUseCase.java",
                "generated/hola/hola-app/pom.xml",
                "generated/hola/hola-custom/pom.xml",
                "generated/hola/hola-custom/src/main/java/com/ejemplo/hola/custom/SaludarStepsImpl.java",
                "generated/hola/hola-custom/target/hola-custom.jar");
        for (var f : files) {
            var p = dir.resolve(f);
            Files.createDirectories(p.getParent());
            Files.writeString(p, "x");
        }
        assertEquals(0, git(dir, "init", "-q"));

        assertTrue(ignored(dir, "generated/README.md"));
        assertTrue(ignored(dir, "generated/terraform/main.tf"));
        assertTrue(ignored(dir, "generated/hola/pom.xml"));
        assertTrue(ignored(dir, "generated/hola/saludos/src/main/java/com/ejemplo/hola/saludos/SaludarUseCase.java"));
        assertTrue(ignored(dir, "generated/hola/hola-app/pom.xml"));
        assertTrue(ignored(dir, "generated/hola/hola-custom/target/hola-custom.jar"));
        org.junit.jupiter.api.Assertions.assertFalse(ignored(dir, "generated/hola/hola-custom/pom.xml"));
        org.junit.jupiter.api.Assertions.assertFalse(ignored(dir,
                "generated/hola/hola-custom/src/main/java/com/ejemplo/hola/custom/SaludarStepsImpl.java"));
        org.junit.jupiter.api.Assertions.assertFalse(ignored(dir, "modux/model-driven-store-schema.json"));
    }

    private static boolean ignored(Path dir, String file) throws Exception {
        // 0: ignored, 1: not ignored
        var code = git(dir, "check-ignore", "-q", file);
        if (code > 1) throw new AssertionError("git check-ignore failed for " + file);
        return code == 0;
    }

    private static int git(Path dir, String... args) throws Exception {
        var cmd = new java.util.ArrayList<String>();
        cmd.add("git");
        cmd.addAll(java.util.List.of(args));
        return new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
    }
}
