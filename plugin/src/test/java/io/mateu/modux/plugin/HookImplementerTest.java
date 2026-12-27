package io.mateu.modux.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HookImplementerTest {

    @TempDir Path dir;

    private static final String PENDING_HOOK = "class H { void a() { throw new UnsupportedOperationException(\"Pendiente de implementar a\"); } }";

    private Path hook(String name, String source) throws Exception {
        var file = dir.resolve("out/svc/svc-custom/src/main/java/x/" + name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, source);
    }

    private HookImplementer implementer(String answerBody, String build) throws Exception {
        var ai = Files.writeString(dir.resolve("ai.sh"), "cat > /dev/null\ncat <<'EOF'\n" + answerBody + "\nEOF\n");
        return new HookImplementer(new HookImplementer.Settings(
                List.of("sh", ai.toString()), List.of("sh", "-c", build), 1), s -> {});
    }

    @Test
    void portableAnswersAreReviewOnlyAndNeverOverwriteOwnedCode() throws Exception {
        var service = dir.resolve("out/svc");
        var meta = Files.createDirectories(service.resolve(".modux"));
        Files.writeString(meta.resolve("portable.json"), """
                {"profile":"python-fastapi","slug":"svc","ops":[
                  {"name":"Greet","custom":true,"intent":"Say hello"},
                  {"name":"Other","custom":true,"intent":"Say goodbye"}]}
                """);
        var stubs = Files.createDirectories(meta.resolve("scaffolds"));
        var custom = Files.createDirectories(service.resolve("svc-custom/python-fastapi"));
        for (var name : List.of("Greet", "Other")) {
            Files.writeString(stubs.resolve(name + ".txt"), "return None");
            Files.writeString(custom.resolve(name + ".py"), "return None");
        }
        Files.writeString(custom.resolve("Other.py"), "reviewed implementation");
        var proposal = meta.resolve("proposals/python-fastapi/Greet.txt");
        var ai = implementer("proposed source", "exit 1");
        assertEquals(List.of(proposal), ai.implementAll(dir.resolve("out")));
        assertEquals("proposed source", Files.readString(proposal).strip());
        assertEquals("return None", Files.readString(custom.resolve("Greet.py")));
        assertEquals("reviewed implementation", Files.readString(custom.resolve("Other.py")));
        assertFalse(Files.exists(proposal.resolveSibling("Other.txt")));
        Files.writeString(proposal, "review notes");
        assertTrue(ai.implementAll(dir.resolve("out")).isEmpty());
        assertEquals("review notes", Files.readString(proposal));
        Files.delete(proposal);
        Files.writeString(custom.resolve("Greet.py"), "reviewed implementation");
        assertTrue(ai.implementAll(dir.resolve("out")).isEmpty());
    }

    @Test
    void writes_the_implementation_of_a_pending_hook() throws Exception {
        var hook = hook("H.java", PENDING_HOOK);
        implementer("===FILE: x/H.java\nclass H { void a() { } }\n===END", "exit 0").implementAll(dir.resolve("out"));
        assertEquals("class H { void a() { } }", Files.readString(hook));
    }

    @Test
    void a_hook_scaffolded_in_english_is_pending_too() throws Exception {
        // what aggregate-operation-default.ftl scaffolds for a project that does not speak Spanish
        var english = "class D { void execute() { throw new UnsupportedOperationException(\n"
                + "    \"Operation «withdraw» of Book is not implemented yet: An AVAILABLE book becomes WITHDRAWN.\"); } }";
        var hook = hook("D.java", english);
        var written = implementer("===FILE: x/D.java\nclass D { void execute() { } }\n===END", "exit 0").implementAll(dir.resolve("out"));
        assertEquals(List.of(hook), written);
        assertEquals("class D { void execute() { } }", Files.readString(hook));
        // the use-case step and domain-service scaffolds say it the same way
        assertTrue(HookImplementer.PENDING.matcher("\"«reserve» (Checkout) is not implemented yet\"").find());
        assertTrue(HookImplementer.PENDING.matcher("\"«price» of Pricing is not implemented yet\"").find());
        // a developer's own message is not a scaffold
        assertFalse(HookImplementer.PENDING.matcher("throw new IllegalStateException(\"Refunds are not implemented yet\");").find());
    }

    @Test
    void leaves_implemented_hooks_alone() throws Exception {
        var done = hook("Done.java", "class Done { }");
        var written = implementer("nothing", "exit 0").implementAll(dir.resolve("out"));
        assertTrue(written.isEmpty());
        assertEquals("class Done { }", Files.readString(done));
    }

    @Test
    void restores_the_hooks_when_it_never_compiles() throws Exception {
        var hook = hook("H.java", PENDING_HOOK);
        assertThrows(IllegalStateException.class, () -> implementer(
                "===FILE: x/H.java\nbroken\n===END\n===FILE: x/Extra.java\nextra\n===END", "exit 1").implementAll(dir.resolve("out")));
        assertEquals(PENDING_HOOK, Files.readString(hook));
        assertFalse(Files.exists(hook.resolveSibling("Extra.java")));
    }

    @Test
    void refuses_to_write_outside_the_custom_zone() {
        assertThrows(IllegalStateException.class, () -> HookImplementer.parse(
                "===FILE: ../../../evil.java\nx\n===END", dir.resolve("root")));
    }

    @Test
    void the_read_side_and_the_use_case_are_contracts_a_hook_can_use() {
        var base = "ventas/ventas/src/main/java/es/x/ventas/";
        assertTrue(HookImplementer.isContract(Path.of(base + "application/query/ConciertoViewReadModelQueryService.java")));
        assertTrue(HookImplementer.isContract(Path.of(base + "application/usecases/comprar/ComprarUseCase.java")));
        assertTrue(HookImplementer.isContract(Path.of(base + "application/out/remote/ConsultarPrecioClient.java")));
        assertFalse(HookImplementer.isContract(Path.of(base + "infra/out/persistence/ConciertoViewReadModelEntityRepository.java")));
        assertFalse(HookImplementer.isContract(Path.of("ventas/ventas-custom/src/main/java/es/x/custom/DefaultComprarSteps.java")));
    }

    @Test
    void adapts_an_implemented_hook_the_model_changed_under_it() throws Exception {
        // implemented for the old signature: it no longer compiles, though nothing says it is pending
        var hook = hook("Old.java", "class Old { void a() { old(); } }");
        var build = "grep -q old " + hook + " && { echo '[ERROR] " + hook + ":[1,20] cannot find symbol'; exit 1; } || exit 0";
        var written = implementer("===FILE: x/Old.java\nclass Old { void a(int answer) { } }\n===END", build)
                .implementAll(dir.resolve("out"));
        assertEquals(List.of(hook), written);
        assertEquals("class Old { void a(int answer) { } }", Files.readString(hook));
    }

    @Test
    void finds_the_custom_sources_a_failed_build_points_at() throws Exception {
        var hook = hook("H.java", "class H { }");
        var root = dir.resolve("out/svc/svc-custom/src/main/java");
        var output = "[ERROR] /elsewhere/Generated.java:[3,1] x\n[ERROR] " + hook + ":[1,1] cannot find symbol";
        assertEquals(List.of(hook), HookImplementer.customFilesIn(output, root));
    }
}
