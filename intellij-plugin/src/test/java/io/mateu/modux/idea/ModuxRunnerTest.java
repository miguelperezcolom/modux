package io.mateu.modux.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.execution.process.NopProcessHandler;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.util.SystemInfo;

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

    public void testEvolveUsesOnlyTheSelectedCatalogAndKnownRiskLevels() throws Exception {
        var dir = Files.createTempDirectory("modux");
        try {
            for (var model : List.of("modux", ".modux")) {
                for (var level : List.of("LOCAL", "COORDINATED", "CRITICAL")) {
                    var risk = Evolution.level(request("{\"op\":\"evolve\",\"level\":\"" + level + "\"}"));
                    var command = ModuxRunner.evolveCommand(dir.resolve(model), risk);
                    assertEquals(dir.toFile(), command.getWorkDirectory());
                    assertEquals(List.of("-B", "-N", "modux:evolve", "-Dmodux.evolve.level=" + level,
                            "-Dmodux.modelPath=" + model), command.getParametersList().getList());
                }
            }
            assertThrows(IllegalArgumentException.class, () -> ModuxRunner.evolveCommand(dir.resolve("other"), Evolution.Level.LOCAL));
        } finally {
            Files.delete(dir);
        }
    }

    public void testEvolveRejectsIncompleteOrExtendedRequestsAndViewsWithoutACatalog() {
        for (var value : List.of("null", "false", "0", "\"local\"", "[\"LOCAL\"]", "{}", "\"LOCAL extra\"")) {
            assertThrows(IllegalArgumentException.class, () -> Evolution.level(request("{\"op\":\"evolve\",\"level\":" + value + "}")));
        }
        assertThrows(IllegalArgumentException.class, () -> Evolution.level(request("{\"op\":\"evolve\"}")));
        assertThrows(IllegalArgumentException.class, () -> Evolution.level(request(
                "{\"op\":\"evolve\",\"level\":\"LOCAL\",\"root\":\"other\"}")));
        assertFalse(Evolution.available(getProject(), null));
        assertThrows(IllegalStateException.class, () -> ModuxRunner.evolve(getProject(), null, Evolution.Level.LOCAL));
    }

    public void testEvolveRequiresAModuleUnderTheTrustedProject() throws Exception {
        var root = Files.createTempDirectory("modux");
        var model = Files.createDirectory(root.resolve(".modux"));
        var pom = root.resolve("pom.xml");
        try {
            assertFalse(Evolution.insideProject(root, model));
            Files.createFile(pom);
            assertTrue(Evolution.insideProject(root, model));
            assertFalse(Evolution.insideProject(model, model));
        } finally {
            Files.deleteIfExists(pom);
            Files.delete(model);
            Files.delete(root);
        }
    }

    public void testEvolveChecksTheRealPomAndWrapper() throws Exception {
        if (SystemInfo.isWindows) return; // Windows symlinks may require administrator privileges
        var root = Files.createTempDirectory("modux");
        var module = Files.createDirectory(root.resolve("shop"));
        var model = Files.createDirectory(module.resolve(".modux"));
        var outside = Files.createFile(root.resolve("other"));
        var pom = module.resolve("pom.xml");
        var wrapper = module.resolve("mvnw");
        try {
            Files.createSymbolicLink(pom, outside);
            assertFalse(Evolution.insideProject(module, model));
            Files.delete(pom);
            Files.createFile(pom);
            assertTrue(Evolution.insideProject(module, model));
            assertTrue(outside.toFile().setExecutable(true));
            Files.createSymbolicLink(wrapper, outside);
            assertFalse(Evolution.insideProject(module, model));
        } finally {
            for (var file : List.of(wrapper, pom, model, module, outside, root)) Files.deleteIfExists(file);
        }
    }

    public void testEvolveRefusesUnsavedDocumentsOnlyInThisModule() {
        var file = myFixture.addFileToProject("shop/.modux/requirement.yaml", "name: One").getVirtualFile();
        var other = myFixture.addFileToProject("other/.modux/other.yaml", "name: Two").getVirtualFile();
        var manager = FileDocumentManager.getInstance();
        var document = manager.getDocument(file);
        assertNotNull(document);
        WriteCommandAction.runWriteCommandAction(getProject(), () -> document.setText("name: Changed"));
        try {
            assertTrue(Evolution.unsaved(getProject(), file.getParent()));
            assertFalse(Evolution.unsaved(getProject(), other.getParent()));
        } finally {
            manager.saveDocument(document);
        }
        assertFalse(Evolution.unsaved(getProject(), file.getParent()));
    }

    public void testTheSharedRunGuardBlocksWhileAnotherProcessIsActive() {
        var process = new NopProcessHandler();
        process.startNotify();
        getProject().putUserData(ModuxRunner.RUNNING, process);
        try {
            assertTrue(ModuxRunner.busy(getProject()));
            process.destroyProcess();
            assertFalse(ModuxRunner.busy(getProject()));
        } finally {
            getProject().putUserData(ModuxRunner.RUNNING, null);
        }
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
