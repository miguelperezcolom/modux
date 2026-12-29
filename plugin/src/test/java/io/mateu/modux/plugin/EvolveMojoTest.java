package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.plugin.MojoFailureException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static io.mateu.modux.plugin.EvolutionReport.Status.*;
import static io.mateu.modux.plugin.EvolveMojo.Level.*;
import static org.junit.jupiter.api.Assertions.*;

class EvolveMojoTest {
    @TempDir Path module;
    private static final String STORE = """
            projects:
            - {id: demo, name: Demo, packageName: org.example.demo, outputPath: out, serviceIds: [sales]}
            services:
            - {id: sales, name: Sales, port: 8080, moduleIds: [orders]}
            modules:
            - {id: orders, name: Orders, main: true, boundedContextId: orders-context}
            boundedContexts:
            - {id: orders-context, name: Orders, useCaseIds: [sell]}
            useCases:
            - {id: sell, name: Sell, exposedAsRest: true}
            requirements:
            - {id: r1, name: Sale, criterion: One receipt, resolvedByIds: [sell]}
            functionalAnalyses:
            - {id: af1, name: Sales, requirementIds: [r1], useCaseIds: [sell]}
            decisions:
            - {id: d1, name: Receipt, status: PROPOSED, decision: Keep a receipt, rationale: Reconciliation}
            hlas:
            - {id: h1, name: Orders, analysisIds: [af1], decisionIds: [d1], reviewProfiles: [TOGAF, LIFECYCLE]}
            """;

    private EvolveMojo mojo(String risk) {
        var mojo = new EvolveMojo();
        mojo.basedir = module.toFile();
        mojo.modelPath = "model.yaml";
        mojo.level = risk;
        return mojo;
    }

    private JsonNode result() throws Exception {
        return new ObjectMapper().readTree(module.resolve("target/modux-evolve.json").toFile());
    }

    @Test
    void refreshesDocumentsContractsAndCodeAndReportsARejectionInsteadOfTheOldPass() throws Exception {
        var model = Files.writeString(module.resolve("model.yaml"), STORE);
        var original = System.getProperty("modux.model-file");
        var goal = mojo("LOCAL");
        goal.execute();
        assertEquals(original, System.getProperty("modux.model-file"));
        assertEquals("PASSED", result().path("status").asText());
        var firstRun = result().path("runId").asText();
        assertFalse(firstRun.isBlank());
        for (String file : new String[]{"docs/af/sales.md", "docs/hla/orders.md", "docs/hla/orders.togaf.html",
                "docs/hla/orders.lifecycle.json", "docs/adr/receipt.md", "docs/arc42/architecture.md",
                "HLA.generated.md", "model-driven-store-schema.json", "out/docs/catalog.json",
                "out/docs/changes.json", "out/sales/pom.xml", "out/.modux/generated-manifest.json"}) {
            assertTrue(Files.isRegularFile(module.resolve(file)), file);
        }
        try (var files = Files.list(module.resolve("out/docs/openapi"))) {
            assertTrue(files.findAny().isPresent());
        }
        assertTrue(Files.readString(module.resolve("docs/af/sales.md")).contains("One receipt"));
        var custom = Files.writeString(module.resolve("out/sales/sales-custom/owned.txt"), "Keep this");
        var template = Files.writeString(module.resolve("docs/arc42/template.md"), "# Human notes");
        Files.writeString(model, STORE.replace("One receipt", "One receipt per booking"));
        goal.execute();
        assertTrue(Files.readString(module.resolve("docs/af/sales.md")).contains("One receipt per booking"));
        assertEquals("Keep this", Files.readString(custom));
        assertEquals("# Human notes", Files.readString(template));
        assertNotEquals(firstRun, result().path("runId").asText());

        Files.writeString(model, STORE.replace("resolvedByIds: [sell]", "resolvedByIds: [missing]"));
        assertThrows(MojoFailureException.class, goal::execute);
        assertEquals("FAILED", result().path("status").asText());
        assertEquals("validate", result().at("/steps/1/name").asText());
        assertEquals("FAILED", result().at("/steps/1/status").asText());
        assertEquals(original, System.getProperty("modux.model-file"));
    }

    @Test
    void acceptsAnAbsoluteModuleAliasAndNpmToolsButRejectsLinkedDestinations() throws Exception {
        module = Files.createDirectory(module.resolve("real"));
        var alias = Files.createSymbolicLink(module.resolveSibling("workspace"), module);
        Files.writeString(module.resolve("model.yaml"), STORE);
        var goal = mojo("LOCAL");
        goal.basedir = alias.toFile();
        goal.modelPath = alias.resolve("model.yaml").toString();
        goal.outputPath = alias.resolve("out").toString();
        var outside = Files.createDirectory(module.resolveSibling("external"));
        for (String folder : new String[]{"docs", "out/sales/ui"}) {
            var npm = Files.createDirectories(module.resolve(folder));
            Files.writeString(npm.resolve("package.json"), "{}");
            var bin = Files.createDirectories(npm.resolve("node_modules/.bin"));
            Files.createSymbolicLink(bin.resolve("tool"), outside);
        }
        goal.execute();
        assertEquals("PASSED", result().path("status").asText());
        for (String destination : new String[]{"docs/af/link", "out/sales/ui/link", "out/sales/ui/node_modules-link"}) {
            var link = Files.createSymbolicLink(module.resolve(destination), outside);
            assertThrows(MojoFailureException.class, goal::execute);
            assertEquals("FAILED", result().path("status").asText());
            Files.delete(link);
        }
        goal.outputPath = alias.resolve("../external").toString();
        assertThrows(MojoFailureException.class, goal::execute);
        try (var files = Files.list(outside)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void rejectsUnknownRiskAndOutputOutsideTheModuleBeforeGeneration() throws Exception {
        Files.writeString(module.resolve("model.yaml"), STORE);
        assertThrows(MojoFailureException.class, mojo("UNKNOWN")::execute);
        assertEquals("FAILED", result().path("status").asText());
        var goal = mojo("LOCAL");
        goal.outputPath = "../unowned-output";
        assertThrows(MojoFailureException.class, goal::execute);
        assertEquals("FAILED", result().path("status").asText());
        assertFalse(Files.exists(module.resolve("model-driven-store-schema.json")));
    }

    private EvolutionReport.Status compatibility(EvolveMojo.Level risk) throws Exception {
        var report = new EvolutionReport(module.resolve("result.json"), risk.name());
        report.pass("Checked");
        mojo(risk.name()).compatibility(report, risk, module.resolve("modux"), module.resolve("out"));
        return report.finish(true);
    }

    @Test
    void refusesMissingOrUnrelatedBaselinesAndAppliesRolloutGateAtCriticalRisk() throws Exception {
        var model = Files.createDirectory(module.resolve("modux"));
        var docs = Files.createDirectories(module.resolve("out/docs"));
        var catalog = Files.writeString(docs.resolve("catalog.json"), """
                {"catalogVersion":2,"project":"Shop","services":[{"name":"Sales"}],"topics":{},
                 "apis":[{"service":"Sales","useCase":"Sell","method":"POST","path":"/v1/sell"}]}
                """);
        assertEquals(PASSED, compatibility(LOCAL));
        assertEquals(BLOCKED, compatibility(COORDINATED));
        var baseline = Files.writeString(docs.resolve("catalog.baseline.json"), "{}");
        assertEquals(BLOCKED, compatibility(CRITICAL));
        Files.writeString(baseline, Files.readString(catalog).replace("Shop", "Elsewhere"));
        assertEquals(BLOCKED, compatibility(COORDINATED));
        Files.writeString(baseline, Files.readString(catalog));
        assertEquals(PASSED, compatibility(CRITICAL));
        Files.writeString(catalog, Files.readString(catalog).replace("/v1/sell", "/v2/sell"));
        var entry = Changes.of(model, module.resolve("out")).record("change");
        assertEquals(BLOCKED, compatibility(COORDINATED));
        Files.writeString(entry, Files.readString(entry).replace("why: \"\"", "why: New contract")
                .replace("approvedBy: []", "approvedBy: [Reviewer]"));
        assertEquals(PASSED, compatibility(COORDINATED));
        assertEquals(BLOCKED, compatibility(CRITICAL));
        Files.writeString(entry, Files.readString(entry).replace("migration: \"\"", "migration: Dual read")
                .replace("deployment: \"\"", "deployment: Consumer first")
                .replace("rollback: \"\"", "rollback: Use v1")
                .replace("verificationEvidence: \"\"", "verificationEvidence: CI-17"));
        assertEquals(PASSED, compatibility(CRITICAL));
        Files.writeString(Files.createDirectory(docs.resolve("grpc")).resolve("orders.proto"), "");
        assertEquals(BLOCKED, compatibility(CRITICAL));
        assertEquals(PASSED, compatibility(LOCAL));
    }

    @Test
    void anInterruptedRunCannotBeReportedAsPassed() throws Exception {
        var file = module.resolve("result.json");
        var report = new EvolutionReport(file, "CRITICAL");
        report.pass("Configuration complete");
        assertEquals("RUNNING", new ObjectMapper().readTree(file.toFile()).path("status").asText());
        assertEquals(FAILED, report.finish(false));
        report = new EvolutionReport(file, "LOCAL");
        report.start("generate");
        assertEquals(FAILED, report.finish(true));
    }
}
