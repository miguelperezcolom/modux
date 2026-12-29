package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PortableProposalTest {
    private static final String MODEL = """
            {"profile":"python-fastapi","slug":"svc","port":"8080","ops":[
              {"name":"Greet","custom":true,"intent":"Say hello","inputs":[{"name":"name","type":"string"}]}]}
            """;

    @TempDir Path output;
    private Path manifest, hook, scaffold, proposal, provenance;
    private final List<String> log = new ArrayList<>();
    private HookImplementer ai;

    @BeforeEach
    void generate() throws Exception {
        var service = output.resolve("svc");
        var metadata = Files.createDirectories(service.resolve(".modux"));
        manifest = Files.writeString(metadata.resolve("portable.json"), MODEL);
        scaffold = Files.writeString(Files.createDirectories(metadata.resolve("scaffolds")).resolve("Greet.txt"), "return None");
        hook = Files.copy(scaffold, Files.createDirectories(service.resolve("svc-custom/python-fastapi")).resolve("Greet.py"));
        proposal = metadata.resolve("proposals/python-fastapi/Greet.txt");
        provenance = proposal.resolveSibling("Greet.json");
        ai = new HookImplementer(new HookImplementer.Settings(
                List.of("sh", "-c", "cat >/dev/null; echo answer"), List.of("false"), 1), log::add);
    }

    private void stale(String reason) {
        log.clear();
        assertThrows(IOException.class, () -> ai.checkProposals(output));
        assertTrue(log.stream().anyMatch(line -> line.contains(reason)), log.toString());
    }

    @Test
    void evolutionOnlyReviewsExistingProposals() throws Exception {
        var goal = new EvolveMojo();
        var report = new EvolutionReport(output.resolve("result.json"), "LOCAL");
        report.pass("Configuration complete");
        goal.proposals(report, output, true);
        assertFalse(Files.exists(proposal));
        ai.implementAll(output);
        goal.proposals(report, output, true);
        assertEquals(EvolutionReport.Status.PASSED, report.finish(true));
        Files.writeString(hook, "Reviewed code");
        report = new EvolutionReport(output.resolve("result.json"), "CRITICAL");
        report.pass("Configuration complete");
        goal.proposals(report, output, true);
        assertEquals(EvolutionReport.Status.FAILED, report.finish(true));
        assertEquals("Reviewed code", Files.readString(hook));
        assertEquals("answer", Files.readString(proposal).strip());
    }

    @Test
    void provenanceIsPortableAndInsensitiveToJsonObjectOrder() throws Exception {
        assertEquals(List.of(proposal), ai.implementAll(output));
        var json = new ObjectMapper().readTree(provenance.toFile());
        assertEquals("svc-custom/python-fastapi/Greet.py", json.required("hook").asText());
        for (var key : List.of("modelSha256", "operationSha256", "scaffoldSha256", "proposalSha256"))
            assertTrue(json.required(key).asText().matches("[a-f0-9]{64}"));
        assertFalse(Files.readString(provenance).contains("Say hello"));
        Files.writeString(manifest, MODEL.replace("\"name\":\"Greet\",\"custom\":true", "\"custom\":true, \"name\":\"Greet\""));
        ai.checkProposals(output);
        assertTrue(ai.implementAll(output).isEmpty());
    }

    @Test
    void changedContractIntentAndServiceAreReportedWithoutTouchingReviewedFiles() throws Exception {
        ai.implementAll(output);
        var original = Files.readString(provenance);
        Files.writeString(manifest, MODEL.replace("Say hello", "Say goodbye"));
        stale("contract or intent");
        Files.writeString(manifest, MODEL.replace("string", "integer"));
        stale("contract or intent");
        Files.writeString(manifest, MODEL.replace("\"type\":\"string\"", "\"type\":\"string\",\"classification\":\"PII\""));
        stale("contract or intent");
        Files.writeString(manifest, MODEL.replace("8080", "8000"));
        stale("service model");
        Files.writeString(manifest, MODEL.replace("true", "false"));
        stale("no matching custom operation");
        assertTrue(ai.implementAll(output).isEmpty());
        assertEquals(original, Files.readString(provenance));
        assertEquals("answer", Files.readString(proposal).strip());
        assertEquals("return None", Files.readString(hook));
    }

    @Test
    void editedOrIncompletePairsRemainUnderReview() throws Exception {
        ai.implementAll(output);
        Files.writeString(scaffold, "new signature");
        stale("scaffold missing or changed");
        Files.writeString(scaffold, "return None");
        Files.writeString(hook, "reviewed");
        stale("owned hook");
        Files.writeString(hook, "return None");
        Files.writeString(proposal, "my notes");
        stale("proposal text edited");
        Files.writeString(provenance, "{");
        stale("invalid provenance");
        Files.delete(provenance);
        stale("missing provenance");
        assertTrue(ai.implementAll(output).isEmpty());
        assertEquals("my notes", Files.readString(proposal));
        Files.delete(proposal);
        assertEquals(List.of(proposal), ai.implementAll(output));
        Files.delete(proposal);
        stale("missing proposal text");
        assertTrue(ai.implementAll(output).isEmpty());
        assertFalse(Files.exists(proposal));
    }

    @Test
    void checkOnlySkipsNewHooksAndNeverInvokesTheCommand() throws Exception {
        var check = new HookImplementer(new HookImplementer.Settings(List.of("false"), List.of("false"), 1), log::add);
        assertThrows(IOException.class, () -> check.checkProposals(Files.createDirectory(output.resolve("empty"))));
        check.checkProposals(output);
        assertFalse(Files.exists(proposal.getParent()));
        ai.implementAll(output);
        check.checkProposals(output);
    }

    @Test
    void anAnswerForAnOperationChangedDuringCompletionIsDiscarded() {
        var changing = new HookImplementer(new HookImplementer.Settings(
                List.of("sh", "-c", "cat >/dev/null; echo '{}' > \"$1\"; echo answer", "sh", manifest.toString()),
                List.of("false"), 1), log::add);
        assertTrue(assertThrows(IOException.class, () -> changing.implementAll(output)).getMessage().contains("changed during"));
        assertFalse(Files.exists(proposal));
        assertFalse(Files.exists(provenance));
    }
}
