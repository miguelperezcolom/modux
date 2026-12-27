package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DeploymentsMojoTest {
    @TempDir Path root;
    private final DeploymentsMojo goal = new DeploymentsMojo();
    private Path snapshot;
    private Path docs;

    @BeforeEach
    void model() throws Exception {
        var path = Files.writeString(root.resolve("model.yaml"), """
                projects:
                - {id: shop, name: Shop, serviceIds: [sales, billing]}
                deployments:
                - id: deployment-shop
                  environments:
                  - {environment: DEV, kubernetesToken: never-print}
                  - {environment: QA}
                services:
                - {id: sales, name: Sales}
                - {id: billing, name: Billing}
                """);
        goal.modelPath = path.toString();
        goal.outputPath = root.resolve("out").toString();
        docs = root.resolve("out/docs");
        snapshot = Files.createDirectories(root.resolve("changes")).resolve("deployments.json");
    }

    @Test
    void twoDeploymentsMayShareAnEnvironmentButNoneNamesItTwice() throws Exception {
        var model = Path.of(goal.modelPath);
        var one = Files.readString(model);
        Files.writeString(model, one.replace("services:\n- {id: sales", """
                - id: deployment-back-office
                  environments:
                  - {environment: DEV}
                  - {environment: PROD}
                services:
                - {id: sales"""));
        goal.execute();
        var report = new ObjectMapper().readTree(docs.resolve("deployments.json").toFile());
        assertEquals("[\"DEV\",\"QA\",\"PROD\"]", report.get("environments").toString());

        Files.writeString(model, one.replace("- {environment: QA}", "- {environment: DEV}"));
        assertTrue(assertThrows(MojoExecutionException.class, goal::execute).getMessage().contains("Duplicate model environment DEV"));
    }

    @Test
    void comparesAllCellsAndLeavesBothReportsAfterCheckFailure() throws Exception {
        var input = """
                {"environments":["DEV","PROD"],"deployments":[
                  {"serviceId":"sales","environment":"PROD","desired":"1.3","versions":["1.2","1.3"],"observedAt":"2026-12-01T10:00:00Z","source":"delivery|<test>"},
                  {"serviceId":"sales","environment":"DEV","versions":["1.3"],"observedAt":"2026-12-01T11:00:00+01:00"},
                  {"serviceId":"sales","environment":"QA","versions":[],"observedAt":"2026-12-01T10:00:00Z"},
                  {"serviceId":"billing","environment":"DEV","desired":"1","versions":["1"],"observedAt":"2026-12-01T10:00:00Z"},
                  {"serviceId":"billing","environment":"QA","desired":"2","versions":["1"],"observedAt":"2026-12-01T10:00:00Z"},
                  {"serviceId":"billing","environment":"PROD","desired":"3"}
                ]}
                """;
        Files.writeString(snapshot, input);
        goal.check = true;
        var error = assertThrows(MojoExecutionException.class, goal::execute);
        assertTrue(error.getMessage().contains("billing/QA DRIFT"), error.getMessage());
        assertTrue(error.getMessage().contains("billing/PROD UNKNOWN"));
        var report = Files.readString(docs.resolve("deployments.json"));
        var tree = new ObjectMapper().readTree(report);
        assertEquals("[\"DEV\",\"QA\",\"PROD\"]", tree.get("environments").toString());
        var cells = tree.at("/services/1/deployments");
        assertEquals("delivery|<test>", cells.get(2).get("source").asText());
        assertEquals("[]", cells.get(1).get("versions").toString());
        assertFalse(tree.at("/services/0/deployments/2").has("versions"));
        assertFalse(report.contains("never-print"));
        var md = Files.readString(docs.resolve("deployments.md"));
        for (var value : List.of("UNKNOWN", "STOPPED", "RUNNING", "DRIFT", "MIXED", "MATCH",
                "1.2, 1.3", "delivery&#124;&lt;test&gt;", "2026-12-01T10:00:00Z")) assertTrue(md.contains(value), md);
        goal.check = false;
        goal.execute();
        assertEquals(report, Files.readString(docs.resolve("deployments.json")));
        assertEquals(input, Files.readString(snapshot));
    }

    @Test
    void defaultsToUnknownAndChecksOnlyDeclaredTargetsWhenOverridden() throws Exception {
        goal.execute();
        assertTrue(Files.readString(docs.resolve("deployments.md")).contains("UNKNOWN"));
        goal.check = true;
        assertThrows(MojoExecutionException.class, goal::execute);
        goal.snapshot = root.resolve("delivery.json").toString();
        assertThrows(MojoExecutionException.class, goal::execute);
        Files.writeString(Path.of(goal.snapshot), """
                {"environments":[],"deployments":[{"serviceId":"sales","environment":"DEV",
                  "desired":"1","versions":["1"],"observedAt":"2026-12-01T10:00:00Z"}]}
                """);
        goal.execute();
    }

    @Test
    void includesLegacyProjectEnvironmentsWithoutMigratingTheModel() throws Exception {
        var path = Path.of(goal.modelPath);
        var original = """
                projects:
                - id: shop
                  environments: [{environment: STAGE}]
                services: [{id: sales, name: Sales}]
                """;
        Files.writeString(path, original);
        goal.execute();
        assertTrue(Files.readString(docs.resolve("deployments.md")).contains("| Service | STAGE |"));
        assertEquals(original, Files.readString(path));
    }

    @Test
    void rejectsInvalidObservationsBeforePublishing() throws Exception {
        var cell = "{\"serviceId\":\"sales\",\"environment\":\"DEV\"";
        for (var invalid : List.of(cell + "}," + cell + "}", cell.replace("sales", "other") + "}",
                cell.replace("DEV", "other") + "}", cell + ",\"versions\":[]}", cell + ",\"versions\":null}",
                cell + ",\"observedAt\":\"2026-12-01\"}", cell + ",\"desired\":1}", cell + ",\"version\":\"1\"}",
                cell + ",\"serviceId\":\"sales\"}")) {
            Files.writeString(snapshot, "{\"environments\":[],\"deployments\":[" + invalid + "]}");
            assertThrows(MojoExecutionException.class, goal::execute, invalid);
        }
        assertFalse(Files.exists(docs));
    }

    @Test
    void checksOnlySelectedEnvironmentAndPreservesTheFullMatrix() throws Exception {
        Files.writeString(snapshot, """
                {"environments":[],"deployments":[
                  {"serviceId":"sales","environment":"DEV","versions":["1","2"],"observedAt":"2026-01-01T10:00:00Z"},
                  {"serviceId":"sales","environment":"QA","desired":"2","versions":["2"],"observedAt":"2026-12-01T11:00:00+01:00"}
                ]}
                """);
        goal.check = true;
        goal.environment = "QA";
        goal.maxAge = "PT15M";
        goal.clock = Clock.fixed(Instant.parse("2026-12-01T10:15:00Z"), ZoneOffset.UTC);
        goal.execute();
        var report = Files.readString(docs.resolve("deployments.json"));
        assertTrue(report.contains("MIXED"));
        goal.clock = Clock.fixed(Instant.parse("2026-12-01T10:15:00.001Z"), ZoneOffset.UTC);
        assertTrue(assertThrows(MojoExecutionException.class, goal::execute).getMessage().contains("sales/QA stale"));
        assertEquals(report, Files.readString(docs.resolve("deployments.json")));
        goal.clock = Clock.fixed(Instant.parse("2026-12-01T09:59:59Z"), ZoneOffset.UTC);
        assertTrue(assertThrows(MojoExecutionException.class, goal::execute).getMessage().contains("future"));
        goal.maxAge = null;
        goal.execute();
        goal.environment = null;
        assertTrue(assertThrows(MojoExecutionException.class, goal::execute).getMessage().contains("sales/DEV MIXED"));
    }

    @Test
    void rejectsInactiveInvalidAndEmptyChecks() throws Exception {
        goal.environment = "DEV";
        assertTrue(assertThrows(MojoExecutionException.class, goal::execute).getMessage().contains("check=true"));
        goal.check = true;
        assertTrue(assertThrows(MojoExecutionException.class, goal::execute).getMessage().contains("No desired versions"));
        goal.environment = "PRODD";
        assertTrue(assertThrows(MojoExecutionException.class, goal::execute).getMessage().contains("Unknown deployment environment"));
        goal.environment = null;
        for (String value : List.of("PT0S", "-PT1H", "15 minutes", "")) {
            goal.maxAge = value;
            assertTrue(assertThrows(MojoExecutionException.class, goal::execute).getMessage().contains("maxAge"));
        }
    }
}
