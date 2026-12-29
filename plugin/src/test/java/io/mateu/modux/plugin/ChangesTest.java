package io.mateu.modux.plugin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChangesTest {

    private static final String CATALOG = """
            {"services":[{"name":"Sales","owner":"Team A"},{"name":"Billing","owner":"Team B"}],
             "apis":[{"service":"Sales","useCase":"Sell","method":"POST","path":"/v1/sell"}],
             "topics":{"sold":{"event":"Sold","producers":["Sales"],"consumers":["Billing (subscription OnSold)"]}},
             "dependencies":[{"from":"Billing","fromKind":"service","to":"Sales","toKind":"service","kind":"calls","via":"Sell"}],
             "aggregates":[]}""";

    @TempDir Path dir;
    private Path model;
    private Path system;

    @BeforeEach
    void setUp() throws Exception {
        model = Files.createDirectories(dir.resolve("modux"));
        system = dir.resolve("out");
        Files.createDirectories(system.resolve("docs/avro"));
        Files.writeString(system.resolve("docs/avro/Sold.avsc"), "{}");
        catalog(CATALOG);
    }

    private void catalog(String json) throws Exception {
        Files.writeString(system.resolve("docs/catalog.json"), json);
    }

    private Changes changes() throws Exception {
        return Changes.of(model, system);
    }

    @Test
    void whatBreaksWaitsForARecordThatSaysWhyAndWho() throws Exception {
        assertNull(changes().baseline());
        changes().release("1.0");
        assertTrue(Files.exists(model.resolve("schemas/avro/Sold.avsc")));
        assertEquals(List.of(), changes().items());
        assertEquals("1.0", changes().baseline());

        // the event is gone, with its consumer; the path moved
        catalog(CATALOG.replaceAll("\"topics\":\\{.*?]}}", "\"topics\":{}").replace("/v1/sell", "/v2/sell"));
        var pending = changes().pending();
        assertEquals(List.of("api Sales Sell: moved from POST /v1/sell to POST /v2/sell",
                "event Sold: no longer published (was on sold)"), pending.stream().map(Changes.Item::key).toList());
        pending.forEach(i -> assertEquals(List.of("Billing (Team B)"), i.affects()));
        assertThrows(IllegalStateException.class, () -> changes().release("2.0"));

        var record = changes().record("new-api");
        // started, not accepted: nobody has said why
        assertEquals(2, changes().pending().size());
        Files.writeString(record, Files.readString(record).replace("why: \"\"", "why: \"Billing | reads v2\"").replace("approvedBy: []", "approvedBy: [Team B]"));
        assertEquals(List.of(), changes().pending());
        // what the editor shows
        var told = new com.fasterxml.jackson.databind.ObjectMapper().readTree(changes().json());
        assertEquals("new-api.yaml", told.at("/items/0/acceptedIn").asText());
        assertEquals("Billing (Team B)", told.at("/items/0/affects/0").asText());
        assertThrows(java.nio.file.FileAlreadyExistsException.class, () -> changes().record("new-api"));

        var released = changes().release("2.0");
        assertTrue(Files.exists(released.resolve("new-api.yaml")));
        assertFalse(Files.exists(record));
        var log = Files.readString(released.resolve("changes.md"));
        List.of("# Changes in 2.0", "| Billing (Team B) | new-api.yaml |", "(approved by Team B)")
                .forEach(t -> assertTrue(log.contains(t), log));
        assertEquals(List.of(), changes().items());
    }

    @Test
    void losingOneEmissionRequiresReviewEvenIfTheEventAndItsTopicStillExist() throws Exception {
        var before = CATALOG.replace("\"aggregates\":[]", """
                "aggregates":[{"name":"Order","commands":[{"name":"Sell","emits":["Sold"]},
                                                           {"name":"Resell","emits":["Sold"]}]}]""");
        catalog(before);
        changes().release("1.0");
        catalog(before.replace("\"Sell\",\"emits\":[\"Sold\"]", "\"Sell\",\"emits\":[]"));

        var pending = changes().pending();
        assertEquals(List.of("event Sold: aggregate Order command Sell no longer emits it"),
                pending.stream().map(Changes.Item::key).toList());
        assertEquals(List.of("Billing (Team B)"), pending.getFirst().affects());
        assertThrows(IllegalStateException.class, () -> changes().release("2.0"));

        var record = changes().record("replace-sale-notification");
        Files.writeString(record, Files.readString(record).replace("why: \"\"", "why: Billing uses a separate feed")
                .replace("approvedBy: []", "approvedBy: [Team B]"));
        changes().release("2.0");
        assertEquals(List.of(), changes().items());
    }

    @Test
    void changingAGuardAgainInvalidatesTheEarlierApproval() throws Exception {
        var before = CATALOG.replace("\"aggregates\":[]", """
                "aggregates":[{"name":"Order","lifecycle":{"states":["Open","Paid"],"transitions":[
                  {"command":"Pay","from":"Open","to":"Paid","guard":"amount > 0"}]}}]""");
        catalog(before);
        changes().release("1.0");
        catalog(before.replace("amount > 0", "amount > 1"));
        assertEquals(1, changes().pending().size());
        var record = changes().record("minimum-amount");
        Files.writeString(record, Files.readString(record).replace("why: \"\"", "why: Minimum payment is one unit")
                .replace("approvedBy: []", "approvedBy: [Team A]"));
        assertEquals(List.of(), changes().pending());

        catalog(before.replace("amount > 0", "amount > 2"));
        assertEquals(List.of("aggregate Order: command Pay from Open changed from [Paid when amount > 0] to [Paid when amount > 2]"),
                changes().pending().stream().map(Changes.Item::key).toList());
        assertThrows(IllegalStateException.class, () -> changes().release("2.0"));
    }

    private void run(boolean strict, boolean fail, String release) throws Exception {
        var mojo = new ChangesMojo();
        var input = Files.writeString(model.resolve("model.yaml"), "projects: [{id: p, name: Shop}]");
        for (var setting : java.util.Map.of("modelPath", input.toString(), "outputPath", system.toString(),
                "strict", strict, "fail", fail, "release", release).entrySet()) {
            var field = ChangesMojo.class.getDeclaredField(setting.getKey());
            field.setAccessible(true);
            field.set(mojo, setting.getValue());
        }
        mojo.execute();
    }

    private String approved(Path file) throws Exception {
        return Files.readString(file).replace("why: \"\"", "why: Replace the old API")
                .replace("approvedBy: []", "approvedBy: [Billing]");
    }

    @Test
    void strictChecksAndReleasesRequireOneCompletePlanAndLeaveTheBaselineIntactOnFailure() throws Exception {
        run(true, true, "1.0");
        catalog(CATALOG.replace("/v1/sell", "/v2/sell"));
        var file = changes().record("switch");
        var partial = approved(file).replace("migration: \"\"", "migration: Backfill in batches")
                .replace("deployment: \"\"", "deployment: Update Billing first")
                .replace("rollback: \"\"", "rollback: Keep v1 available")
                .replace("verificationEvidence: \"\"", "verificationEvidence: \"   \"");
        Files.writeString(file, partial);
        run(false, true, "");
        run(true, false, "");
        var refusal = assertThrows(org.apache.maven.plugin.MojoExecutionException.class, () -> run(true, true, ""));
        assertTrue(refusal.getMessage().contains("switch.yaml needs verificationEvidence"));
        assertThrows(org.apache.maven.plugin.MojoExecutionException.class, () -> run(true, false, "2.0"));
        assertFalse(Files.exists(model.resolve("changes/released/2.0")));
        assertTrue(Files.exists(file));
        assertEquals("1.0", changes().baseline());
        var report = new com.fasterxml.jackson.databind.ObjectMapper().readTree(system.resolve("docs/changes.json").toFile());
        assertEquals("verificationEvidence", report.at("/items/0/missingRollout/0").asText());

        Files.writeString(file, partial.replace("verificationEvidence: \"   \"", "verificationEvidence: staging/run-42"));
        run(true, true, "2.0");
        var archived = model.resolve("changes/released/2.0");
        assertTrue(Files.readString(archived.resolve("switch.yaml")).contains("staging/run-42"));
        var markdown = Files.readString(archived.resolve("changes.md"));
        for (var text : List.of("Backfill in batches", "Update Billing first", "Keep v1 available", "staging/run-42")) {
            assertTrue(markdown.contains(text));
        }
        assertTrue(Files.readString(archived.resolve("changes.json")).contains("switch.yaml"));
        assertEquals("2.0", changes().baseline());
    }

    @Test
    void plansAreCheckedForRequiredDataButNotSafeChangesAndCannotBeSplicedTogether() throws Exception {
        var before = CATALOG.replace("\"aggregates\":[]", "\"aggregates\":[{\"name\":\"Order\",\"fields\":[]}]");
        catalog(before);
        changes().release("1.0");
        var optional = before.replace("\"fields\":[]", "\"fields\":[{\"name\":\"note\",\"required\":false}]");
        catalog(optional);
        run(true, true, "");
        catalog(optional.replace("false", "true"));
        var draft = changes().record("a");
        var accepted = approved(draft);
        Files.writeString(draft, accepted.replace("migration: \"\"", "migration: Backfill"));
        var other = draft.resolveSibling("b.yaml");
        var almost = accepted.replace("deployment: \"\"", "deployment: Start readers")
                .replace("rollback: \"\"", "rollback: Restore backup")
                .replace("verificationEvidence: \"\"", "verificationEvidence: test-42");
        Files.writeString(other, almost);
        assertThrows(org.apache.maven.plugin.MojoExecutionException.class, () -> run(true, true, ""));
        Files.writeString(other, almost.replace("migration: \"\"", "migration: Backfill"));
        run(true, true, "");
        assertEquals("b.yaml", changes().items().getFirst().acceptedIn());
    }

    @Test
    void aNameCannotLeaveItsFolder() {
        assertThrows(IllegalArgumentException.class, () -> changes().release("../x"));
        assertThrows(IllegalArgumentException.class, () -> changes().record("a/b"));
    }

    @Test
    void whatChangesIsDrawnWithWhoItBreaks() throws Exception {
        var three = CATALOG.replace("{\"name\":\"Billing\"", "{\"name\":\"Stock\"},{\"name\":\"Quiet\"},{\"name\":\"Billing\"");
        catalog(three);
        changes().release("1.0");
        assertFalse(changes().markdown(null).contains("mermaid"), "nothing changed");

        // the path moved, there is an order with a <name>, and Sales asks Stock instead of being asked by Billing
        catalog(three.replace("/v1/sell", "/v2/sell").replace("\"aggregates\":[]", "\"aggregates\":[{\"name\":\"A \\\"<b>\\\"\",\"service\":\"Stock\"}]")
                .replace("{\"from\":\"Billing\",\"fromKind\":\"service\",\"to\":\"Sales\"", "{\"from\":\"Sales\",\"fromKind\":\"service\",\"to\":\"Stock\""));
        var md = changes().markdown(null);
        assertTrue(md.contains("""
                flowchart LR
                    n0["Billing"]:::same
                    n1["Sales<br/>1 breaking"]:::breaking
                    n2["Stock<br/>1 safe"]:::safe
                    n0 -->|"Sell"| n1
                    n1 ==>|"new: calls"| n2
                    n0 -.->|"gone: calls"| n1
                    linkStyle 0 stroke:#c62828"""), md);
        assertFalse(md.contains("Quiet"), md);

        // whoever copies the state of an aggregate reads its fields
        var copied = three.replace("\"aggregates\":[]", "\"aggregates\":[{\"name\":\"Order\",\"service\":\"Sales\",\"fields\":[{\"name\":\"total\",\"type\":\"money\"}]}]")
                .replace("\"dependencies\":[", "\"dependencies\":[{\"from\":\"Stock\",\"fromKind\":\"service\",\"to\":\"Sales\",\"toKind\":\"service\",\"kind\":\"consumes\",\"via\":\"Order\"},");
        catalog(copied);
        changes().release("1.1");
        catalog(copied.replace("money", "string"));
        assertEquals(List.of("Stock"), changes().pending().getFirst().affects());
        assertTrue(changes().markdown(null).contains("|\"Order\"|"));
        catalog(three);
        changes().record("back");
        Files.writeString(model.resolve("changes/back.yaml"), Files.readString(model.resolve("changes/back.yaml")).replace("why: \"\"", "why: \"x\"").replace("approvedBy: []", "approvedBy: [me]"));
        changes().release("1.2");

        // a service that goes, and names that look like something else
        catalog(three.replace("{\"name\":\"Billing\",\"owner\":\"Team B\"}", "{\"name\":\"New \\\"<b>#1\"}"));
        md = changes().markdown(null);
        assertTrue(md.contains("[\"Billing<br/>1 breaking\"]:::gone"), md);
        assertTrue(md.contains("[\"New #quot;#lt;b#gt;#35;1<br/>1 safe\"]:::safe"), md);
    }
}
