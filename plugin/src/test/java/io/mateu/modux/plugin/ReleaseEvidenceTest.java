package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReleaseEvidenceTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path EXAMPLE = Path.of("src/test/resources/release");
    private static final String CATALOG = """
            {"services":[{"name":"Sales"},{"name":"Billing"}],
             "apis":[{"service":"Sales","useCase":"Sell","method":"POST","path":"/v1/sell"}],
             "topics":{}, "dependencies":[], "aggregates":[]}""";
    private static final String ENTRY = """
            title: Migrate sales
            why: Switch to v2
            approvedBy: [alex]
            accepts:
              - "api Sales Sell: moved from POST /v1/sell to POST /v2/sell"
            migration: Support v2
            deployment: Canary
            rollback: Restore v1
            verificationEvidence: build-123
            """;

    @TempDir Path root;
    private final ChangesMojo goal = new ChangesMojo();
    private Path entry;
    private Path bindings;
    private Path catalog;
    private Path archive;
    private String input;

    @BeforeEach
    void prepare() throws Exception {
        goal.modelPath = Files.writeString(root.resolve("model.yaml"), """
                projects:
                - {id: shop, name: Shop, serviceIds: [sales, billing]}
                services:
                - {id: sales, name: Sales}
                - {id: billing, name: Billing}
                """).toString();
        goal.outputPath = root.resolve("out").toString();
        catalog = Files.writeString(Files.createDirectories(root.resolve("out/docs")).resolve("catalog.json"), CATALOG);
        goal.release = "2026.11";
        goal.execute();
        assertFalse(Files.exists(root.resolve("changes/released/2026.11/release.json")));
        Files.writeString(catalog, CATALOG.replace("/v1/", "/v2/"));
        entry = Files.writeString(root.resolve("changes/CHG-1.yaml"), ENTRY);
        input = Files.readString(EXAMPLE.resolve("bindings.json"));
        bindings = Files.writeString(root.resolve("bindings.json"), input);
        goal.bindings = bindings.toString();
        goal.release = "2026.12";
        archive = root.resolve("changes/released/2026.12");
    }

    @Test
    void archivesOnlyTheAcceptedKeysAndReviewersAndRetainsThemAcrossRegeneration() throws Exception {
        goal.strict = true;
        goal.execute();
        assertFalse(Files.exists(entry));
        assertEquals(ENTRY, Files.readString(archive.resolve("CHG-1.yaml")));
        var receipt = archive.resolve("release.json");
        var expected = JSON.readTree(EXAMPLE.resolve("release.json").toFile());
        assertEquals(expected, JSON.readTree(receipt.toFile()));
        assertEquals("CHG-1.yaml", JSON.readTree(archive.resolve("changes.json").toFile()).at("/items/0/acceptedIn").asText());
        assertTrue(JSON.readTree(root.resolve("out/docs/changes.json").toFile()).path("items").isEmpty());
        goal.bindings = null;
        goal.release = null;
        goal.execute();
        assertEquals(expected, JSON.readTree(receipt.toFile()));
    }

    @Test
    void oneRecordCanCoverSeveralTargetsWithoutBypassingStrictMode() throws Exception {
        var target = JSON.readTree(input).at("/targets/0").toString();
        Files.writeString(bindings, input.replace("    {", target.replace("sales", "billing") + ", {"));
        Files.writeString(entry, ENTRY.replace("rollback: Restore v1", ""));
        goal.strict = true;
        rejected();
        goal.strict = false;
        goal.execute();
        var targets = JSON.readTree(archive.resolve("release.json").toFile()).path("targets");
        assertEquals(2, targets.size());
        for (var t : targets) assertFalse(t.at("/changes/0/rolloutComplete").asBoolean(true));
    }

    @Test
    void requiresCoverageForEveryMandatoryRecordAndRejectsAnUnselectedApproval() throws Exception {
        var other = root.resolve("changes/CHG-2.yaml");
        Files.writeString(other, ENTRY);
        Files.writeString(bindings, input.replace("CHG-1", "CHG-2"));
        rejected(); // the selected record for Sell is CHG-1
        Files.writeString(catalog, CATALOG.replace("/v1/", "/v2/").replace("\"method\":", "\"roles\":[\"cashier\"],\"method\":"));
        Files.writeString(other, ENTRY.replace("moved from POST /v1/sell to POST /v2/sell", "now restricted to cashier"));
        Files.writeString(bindings, input);
        rejected(); // the role restriction has no target yet
        Files.writeString(bindings, input.replace("\"CHG-1.yaml\"", "\"CHG-1.yaml\",\"CHG-2.yaml\""));
        goal.execute();
    }

    @Test
    void rejectsMalformedOrUnboundFieldsBeforeClosing() throws Exception {
        var target = JSON.readTree(input).at("/targets/0").toString();
        for (var bad : List.of(
                input.replace("0123456789", "xyz"),
                input.replace("sales", "unknown"),
                input.replace("PROD", " "),
                input.replace("\"1.3\"", "1.3"),
                input.replace("\"CHG-1.yaml\"", ""),
                input.replace("\"CHG-1.yaml\"", "\"CHG-1.yaml\",\"CHG-1.yaml\""),
                input.replace("CHG-1", "CHG-2"),
                input.replace("    {", target + ", {"),
                input.replace("\"revision\":", "\"revision\":null,\"revision\":"),
                input.replace("\"revision\":", "\"approvedBy\":[],\"revision\":"),
                input + "{}")) {
            Files.writeString(bindings, bad);
            rejected();
        }
        Files.writeString(bindings, input);
        Files.writeString(entry, ENTRY.replace("[alex]", "[alex, alex]"));
        rejected();
        Files.writeString(entry, ENTRY.replace("[alex]", "[123]"));
        rejected();
        Files.writeString(entry, ENTRY.replace("build-123", "false"));
        rejected();
        Files.writeString(entry, ENTRY.replace("[alex]", "[]"));
        rejected();
    }

    @Test
    void incompleteArchiveNeverPublishesAReceipt() throws Exception {
        Files.writeString(root.resolve("schemas"), "not a directory");
        Files.createDirectories(root.resolve("out/docs/avro"));
        assertThrows(MojoExecutionException.class, goal::execute);
        assertFalse(Files.exists(archive.resolve("release.json")));
        assertTrue(Files.exists(archive.resolve("release.json.tmp")));
        assertEquals(ENTRY, Files.readString(archive.resolve("CHG-1.yaml")));
    }

    @Test
    void bindingsAreOnlyForClosingARelease() throws Exception {
        goal.release = null;
        rejected();
        goal.release = "2026.12";
        goal.record = "other";
        rejected();
    }

    private void rejected() throws Exception {
        assertThrows(MojoExecutionException.class, goal::execute);
        assertTrue(Files.exists(entry));
        assertFalse(Files.exists(archive));
        assertEquals("2026.11", Changes.of(root, root.resolve("out")).baseline());
    }
}
