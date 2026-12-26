package io.mateu.modux.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.nio.file.Files;
import java.util.List;

/** ▶ on a view: the targets it offers, the commands it runs, and what it reads of their output. */
public class ModuxRunnerTest extends BasePlatformTestCase {

    private static JsonObject request(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    public void testLocalIsAlwaysOffered() {
        var targets = ModuxRunner.targets(request("{}"));

        assertEquals(List.of("local"), targets.stream().map(ModuxRunner.Target::name).toList());
        assertFalse(targets.get(0).remote());
    }

    public void testTheEnvironmentsOfTheModelFollow() {
        var targets = ModuxRunner.targets(request(
                "{\"environments\":[{\"name\":\"dev\"},{\"name\":\"prod\",\"context\":\"cloud\",\"namespace\":\"shop\"}]}"));

        assertEquals(List.of("local", "dev", "prod"), targets.stream().map(ModuxRunner.Target::name).toList());
        assertFalse(targets.get(1).remote());
        assertTrue(targets.get(2).remote());
        assertEquals("Kubernetes cloud / shop", targets.get(2).where());
    }

    public void testValidatesGeneratesAndDeploysInOneMavenRun() throws Exception {
        var command = ModuxRunner.deployCommand(Files.createTempDirectory("modux"), "dev");

        assertTrue(command.getExePath(), command.getExePath().startsWith("mvn"));
        assertEquals(List.of("-B", "modux:validate", "modux:generate", "modux:deploy", "-Dmodux.env=dev"),
                command.getParametersList().getList());
    }

    public void testTheChangesAreToldEvenWhenNobodyAcceptedThem() throws Exception {
        var dir = Files.createTempDirectory("modux");

        assertEquals(List.of("-B", "modux:generate", "modux:changes", "-Dmodux.changes.fail=false"),
                ModuxRunner.changesCommand(dir, null).getParametersList().getList());
        assertTrue(ModuxRunner.changesCommand(dir, "1.0").getParametersList().getList().contains("-Dmodux.changes.release=1.0"));
        assertThrows(IllegalArgumentException.class, () -> ModuxRunner.changesCommand(dir, "1.0 -Dx=y"));
    }

    public void testTheCheckLeavesItsReportAndDoesNotFailOnWhatItFinds() throws Exception {
        var dir = Files.createTempDirectory("modux");

        assertEquals(List.of("-B", "modux:validate", "-Dmodux.validateOnly=true", "-Dmodux.report=" + dir.resolve("target/modux-findings.json")),
                ModuxRunner.checkCommand(dir).getParametersList().getList());
    }

    public void testReadsTheUrlsTheDeployPrints() {
        var output = "[INFO] Modux: deployed 'local' (20261222-130000)\n"
                + "[INFO] Modux:   http://localhost:8091/hola\r\n"
                + "[INFO] see https://example.com for more\n";

        assertEquals(List.of("http://localhost:8091/hola"), List.copyOf(ModuxRunner.urls(output)));
    }

    public void testAViewWithoutAModelCannotRun() {
        assertThrows(IllegalStateException.class, () -> ModuxRunner.start(getProject(), null, new JsonObject()));
    }
}
