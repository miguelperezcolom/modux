package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.logging.SystemStreamLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PortableVerificationTest {
    @TempDir Path module;
    private static final ObjectMapper JSON = new ObjectMapper();

    private EvolveMojo goal(String level) {
        var mojo = new EvolveMojo();
        mojo.level = level;
        mojo.basedir = module.toFile();
        mojo.modelPath = "store.yaml";
        return mojo;
    }

    private JsonNode tests() throws Exception {
        for (var step : JSON.readTree(module.resolve("target/modux-evolve.json").toFile()).path("steps"))
            if (step.path("name").asText().equals("tests")) return step;
        throw new AssertionError("Missing tests step");
    }

    @Test
    void localNeedsNoToolchainAndHigherTiersBlockBeforeExecutingPendingScenarios() throws Exception {
        Files.copy(Path.of("../sample/portable/model-driven-store.yaml"), module.resolve("store.yaml"));
        goal("LOCAL").execute();
        assertEquals("SKIPPED", tests().path("status").asText());
        assertTrue(Files.isRegularFile(module.resolve("generated/docs/catalog.json")));
        for (var tier : List.of("COORDINATED", "CRITICAL")) {
            assertThrows(MojoFailureException.class, () -> goal(tier).execute());
            assertEquals("BLOCKED", tests().path("status").asText());
            assertTrue(tests().path("detail").asText().contains("scenario"));
        }
    }

    @Test
    void staleRuntimeExtraFolderAndUncoveredRouteBlockBeforeAnyBuild() throws Exception {
        var source = Files.readString(Path.of("../sample/portable/model-driven-store.yaml"))
                .replace("  name: FormatItem", """
                          name: FormatItem
                          scenarios:
                          - id: zero
                            when: {label: Coffee, count: "0", active: "false"}
                            result: {title: "Item: Coffee!", total: "0", enabled: "false"}
                        """.stripTrailing())
                .replace("  name: Greet\n", """
                          name: Greet
                          scenarios:
                          - id: hello
                            when: {name: Ada}
                            result: {message: "Hello Ada"}
                        """);
        var model = ModuxModel.read(Files.writeString(module.resolve("store.yaml"), source));
        var output = module.resolve("generated");
        var root = Files.createDirectories(output.resolve("demo/.modux"));
        var manifest = Files.writeString(root.resolve("portable.json"), """
                {"profile":"rust-axum","slug":"demo"}""");
        blocked(model, output, "runtime");
        Files.writeString(manifest, Files.readString(manifest).replace("rust-axum", "java-quarkus"));
        blocked(model, output, "OpenAPI");
        Files.writeString(root.getParent().resolve("openapi.json"), "not-json");
        blocked(model, output, "OpenAPI");
        var api = Files.writeString(root.getParent().resolve("openapi.json"), """
                {"paths":{"/v1/format":{"post":{}}}}""");
        blocked(model, output, "route");
        Files.writeString(api, """
                {"paths":{"/v1/format":{"post":{}},"/v1/greet":{"post":{}}}}""");
        Files.createDirectories(output.resolve("old/old-custom"));
        blocked(model, output, "directories");
    }

    private void blocked(ModuxModel model, Path output, String reason) throws Exception {
        var target = Files.createDirectories(module.resolve("target"));
        var report = new EvolutionReport(target.resolve("modux-evolve.json"), "CRITICAL");
        report.pass("Fixture");
        report.start("tests");
        assertTrue(PortableVerification.verify(report, model, model.data().services(), output,
                true, true, new SystemStreamLog()).isEmpty());
        assertEquals(EvolutionReport.Status.BLOCKED, report.finish(true));
        var message = tests().path("detail").asText();
        assertTrue(message.contains(reason), message);
    }
}
