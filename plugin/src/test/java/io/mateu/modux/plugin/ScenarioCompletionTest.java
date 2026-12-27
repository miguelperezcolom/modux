package io.mateu.modux.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScenarioCompletionTest {

    @TempDir Path dir;
    Path custom;
    final List<String> log = new ArrayList<>();

    private static final String MARK = "// modux-scenario:uc/s1\n";
    private static final String PENDING = "package x;\n" + MARK + "class S1Test { void a() { fail(\"«a» (Uc) is not implemented yet: b\"); } }";
    private static final String WRITTEN = "package x;\n" + MARK + "class S1Test { void a() { assertEquals(1, 1); } }";

    @BeforeEach
    void customZone() throws Exception {
        custom = dir.resolve("out/svc/svc-custom");
        Files.createDirectories(custom.resolve("src/main/java/x"));
    }

    private Path test(String name, String source) throws Exception {
        var file = custom.resolve("src/test/java/x/" + name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, source);
    }

    private List<Path> complete(String answer, String testBuild, String run) throws Exception {
        var ai = Files.writeString(dir.resolve("ai.sh"), "cat > " + dir.resolve("prompt") + "\ncat <<'EOF'\n" + answer + "\nEOF\n");
        return new HookImplementer(new HookImplementer.Settings(List.of("sh", ai.toString()), List.of("true"), 1,
                List.of("sh", "-c", testBuild), List.of("sh", "-c", run)), log::add).implementAll(dir.resolve("out"));
    }

    private static String file(String name, String source) {
        return "===FILE: x/" + name + "\n" + source + "\n===END";
    }

    private static String report(String body) {
        return "mkdir -p svc-custom/target/surefire-reports; echo '<testsuite name=\"x.S1Test\"><testcase name=\"a\">" + body
                + "</testcase></testsuite>' > svc-custom/target/surefire-reports/TEST-x.S1Test.xml";
    }

    @Test
    void a_test_that_does_not_hold_is_kept_and_said() throws Exception {
        var pending = test("S1Test.java", PENDING);
        var written = complete(file("S1Test.java", WRITTEN), "exit 0", report("<failure message=\"expected 1\"/>") + "; exit 1");
        assertEquals(List.of(pending), written);
        assertEquals(WRITTEN, Files.readString(pending));
        assertTrue(log.stream().anyMatch(l -> l.contains("S1Test.java: DOES NOT HOLD")), log.toString());
        assertTrue(Files.readString(dir.resolve("prompt")).contains("The scenario is the truth"));
    }

    @Test
    void the_developers_own_tests_are_neither_asked_for_nor_overwritten() throws Exception {
        var own = test("OwnTest.java", "package x; class OwnTest { } // TODO: more cases");
        assertTrue(complete("nothing", "exit 0", "exit 0").isEmpty());
        test("S1Test.java", PENDING);
        complete(file("S1Test.java", WRITTEN) + "\n" + file("OwnTest.java", "gone"), "exit 0", report(""));
        assertTrue(Files.readString(own).contains("more cases"));
        assertTrue(log.stream().anyMatch(l -> l.contains("S1Test.java: passes")), log.toString());
    }

    @Test
    void what_does_not_compile_or_loses_its_mark_is_put_back() throws Exception {
        var pending = test("S1Test.java", PENDING);
        assertThrows(IllegalStateException.class, () -> complete(
                file("S1Test.java", WRITTEN) + "\n" + file("Helper.java", "x"), "exit 1", "exit 0"));
        assertEquals(PENDING, Files.readString(pending));
        assertFalse(Files.exists(pending.resolveSibling("Helper.java")));
        assertThrows(IllegalStateException.class, () -> complete(file("S1Test.java", WRITTEN.replace(MARK, "")), "exit 0", "exit 0"));
        assertEquals(PENDING, Files.readString(pending));
    }

    @Test
    void the_report_says_what_holds_what_is_pending_and_what_nobody_described() throws Exception {
        var model = dir.resolve("model.yaml");
        Files.writeString(model, """
                projects: [{id: p, name: P}]
                useCases:
                  - {id: uc, name: say hello, scenarios: [{id: s1, name: "With | name", text: a}, {id: s2, name: Later, text: b}, {id: s3, name: New, text: c}]}
                  - {id: other, name: Other}
                """);
        test("S1Test.java", WRITTEN);
        test("S2Test.java", PENDING.replace("uc/s1", "uc/s2").replace("S1Test", "S2Test"));
        var reports = Files.createDirectories(custom.resolve("target/surefire-reports"));
        Files.writeString(reports.resolve("TEST-x.S1Test.xml"), "<testsuite name=\"x.S1Test\"><testcase name=\"a\"/></testsuite>");
        Files.writeString(reports.resolve("TEST-x.S2Test.xml"),
                "<testsuite name=\"x.S2Test\"><testcase name=\"a\"><failure message=\"«a» (Uc) is not implemented yet: b\"/></testcase></testsuite>");
        var site = Files.createDirectories(dir.resolve("out/svc/svc-app/target/site/jacoco-aggregate"));
        Files.writeString(site.resolve("jacoco.csv"), "G,P,C,IM,IC,BM,BC,LM,LC,CM,CC,MM,MC\ng,p,SayHelloUseCase,1,3,1,1,1,3,0,0,0,0\ng,p,Rest,9,0,0,0,4,0,0,0,0,0\n");

        assertThatIssues(ModuxModel.read(model), dir.resolve("out"), "1 pending", "uc/s2", "uc/s3");
        var markdown = TestReport.of(ModuxModel.read(model), dir.resolve("out")).markdown(dir.resolve("out/docs"));

        assertTrue(markdown.contains("scenario that passes:** 1 of 2"), markdown);
        assertTrue(markdown.contains("| svc | 2 | 1 | 0 | 1 | 0 | 38 % | 50 % |"), markdown);
        assertTrue(markdown.contains("| [With \\| name](../svc/svc-custom/src/test/java/x/S1Test.java) | passes | 75 % |"), markdown);
        assertTrue(markdown.contains("| [Later](../svc/svc-custom/src/test/java/x/S2Test.java) | pending |"), markdown);
        assertTrue(markdown.contains("| New | not generated |"), markdown);
        var html = TestReport.of(ModuxModel.read(model), dir.resolve("out")).html();
        assertTrue(html.contains("<td>say hello</td><td>With | name</td><td>passes</td><td>75 %</td>"), html);
        assertTrue(TestReport.of(ModuxModel.read(model), dir.resolve("out")).badge().contains("1 of 2 use cases"));
        assertTrue(markdown.contains("| Other | — | **no scenario** | — |"), markdown);

        // what a requirement is proven with: only an answer about the code there is now
        assertEquals(java.util.Map.of("uc/s1", ScenarioOutcome.PASSES), TestReport.outcomes(ModuxModel.read(model), dir.resolve("out")));
        Files.setLastModifiedTime(test("S1Test.java", WRITTEN), java.nio.file.attribute.FileTime.from(java.time.Instant.now().plusSeconds(60)));
        assertEquals(java.util.Map.of(), TestReport.outcomes(ModuxModel.read(model), dir.resolve("out")));
        assertEquals(java.util.Map.of(), TestReport.outcomes(ModuxModel.read(model), dir.resolve("not generated yet")));
    }

    @Test
    void strict_requires_fresh_complete_results_from_the_service_that_owns_the_test() throws Exception {
        var model = ModuxModel.read(Files.writeString(dir.resolve("model.yaml"), """
                projects: [{id: p, name: P}]
                useCases: [{id: uc, name: Hello, scenarios: [{id: s1, name: Greeting, text: Hello}]}]
                """));
        var out = dir.resolve("out");
        var source = test("S1Test.java", WRITTEN);
        assertThatIssues(model, out, "has no tests", "uc/s1");
        var xml = Files.createDirectories(custom.resolve("target/surefire-reports")).resolve("TEST-x.S1Test.xml");
        var pass = "<testsuite name=\"x.S1Test\"><testcase name=\"a\"/></testsuite>";
        Files.writeString(xml, pass);
        assertTrue(TestReport.of(model, out).strictIssues(out).isEmpty());
        Files.writeString(xml, pass.replace("</testsuite>", "<testcase><skipped/></testcase></testsuite>"));
        assertThatIssues(model, out, "1 skipped");
        Files.writeString(xml, pass.replace("x.S1Test", "x.OtherTest"));
        var other = Files.createDirectories(out.resolve("other/other-custom/target/surefire-reports"));
        Files.writeString(other.resolve(xml.getFileName()), pass);
        assertThatIssues(model, out, "uc/s1");
        Files.writeString(xml, pass);
        Files.setLastModifiedTime(source, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 60000));
        assertThatIssues(model, out, "stale");
        Files.delete(source);
        assertThatIssues(model, out, "not generated");
    }

    private static final String TWO_SERVICES = """
            projects: [{id: p, name: P, serviceIds: [s-svc, s-aaa]}]
            services: [{id: s-svc, name: Svc, moduleIds: [m]}, {id: s-aaa, name: Aaa, moduleIds: [m2]}]
            modules: [{id: m, name: M, boundedContextId: bc, main: true}, {id: m2, name: M2, boundedContextId: bc2, main: true}]
            boundedContexts: [{id: bc, name: Bc, useCaseIds: [uc]}, {id: bc2, name: Bc2}]
            useCases: [{id: uc, name: Hello, scenarios: [{id: s1, name: Greeting, text: Hello}]}]
            """;

    /** A test of {@code service} with the mark of uc/s1 (or not), and what it answered. */
    private void ran(String service, String type, String mark, String body) throws Exception {
        var zone = dir.resolve("out/" + service + "/" + service + "-custom");
        var source = Files.writeString(Files.createDirectories(zone.resolve("src/test/java/x")).resolve(type + ".java"),
                "package x;\n" + mark + "class " + type + " {}");
        Files.setLastModifiedTime(source, java.nio.file.attribute.FileTime.fromMillis(1000)); // older than every answer
        Files.writeString(Files.createDirectories(zone.resolve("target/surefire-reports")).resolve("TEST-x." + type + ".xml"),
                "<testsuite name=\"x." + type + "\"><testcase name=\"a\">" + body + "</testcase></testsuite>");
    }

    @Test
    void only_the_service_that_runs_the_use_case_can_satisfy_its_scenario() throws Exception {
        var model = ModuxModel.read(Files.writeString(dir.resolve("model.yaml"), TWO_SERVICES));
        var out = dir.resolve("out");
        ran("aaa", "S1Test", MARK, "");
        ran("svc", "OtherTest", "", "");
        assertEquals(List.of("uc/s1 not generated"), TestReport.of(model, out).strictIssues(out));

        ran("svc", "S1Test", MARK, "<failure message=\"no\"/>");
        assertThatIssues(model, out, "svc has 1 failed", "uc/s1 **fails**");
        assertEquals(java.util.Map.of("uc/s1", ScenarioOutcome.FAILS), TestReport.outcomes(model, out));

        ran("svc", "S1Test", MARK, "");
        ran("aaa", "S1Test", MARK, "<failure message=\"no\"/>");
        assertEquals(java.util.Map.of("uc/s1", ScenarioOutcome.PASSES), TestReport.outcomes(model, out));
        assertEquals(List.of("aaa has 1 failed, 0 pending, 0 skipped"), TestReport.of(model, out).strictIssues(out));
    }

    @Test
    void a_use_case_deployed_twice_holds_only_if_it_holds_in_both() throws Exception {
        var model = ModuxModel.read(Files.writeString(dir.resolve("model.yaml"), TWO_SERVICES.replace("[m2]", "[m2, m]")));
        var out = dir.resolve("out");
        ran("aaa", "OtherTest", "", "");
        ran("svc", "S1Test", MARK, "");
        assertEquals(List.of("uc/s1 not generated"), TestReport.of(model, out).strictIssues(out));
        ran("aaa", "S1Test", MARK, "");
        assertEquals(List.of(), TestReport.of(model, out).strictIssues(out));
    }

    @Test
    void nobody_vouches_for_a_use_case_the_model_does_not_deploy_among_several_services() throws Exception {
        var model = ModuxModel.read(Files.writeString(dir.resolve("model.yaml"), TWO_SERVICES.replace("useCaseIds: [uc]", "useCaseIds: []")));
        var out = dir.resolve("out");
        ran("svc", "S1Test", MARK, "");
        assertEquals(List.of(), TestReport.of(model, out).strictIssues(out));
        ran("aaa", "S1Test", MARK, "");
        assertEquals(List.of("uc/s1 not generated"), TestReport.of(model, out).strictIssues(out));
    }

    private static void assertThatIssues(ModuxModel model, Path out, String... fragments) throws Exception {
        var issues = TestReport.of(model, out).strictIssues(out);
        for (var fragment : fragments) assertTrue(issues.stream().anyMatch(i -> i.contains(fragment)), issues.toString());
    }

    @Test
    void the_worst_test_of_a_class_is_its_state() throws Exception {
        var xml = Files.writeString(dir.resolve("r.xml"), "<testsuite name=\"T\"><testcase name=\"a\"/><testcase name=\"b\"><error message=\"x\"/></testcase><testcase name=\"c\"><skipped/></testcase></testsuite>");
        var states = new LinkedHashMap<String, TestReport.State>();
        assertEquals(new TestReport.Tests(3, 1, 0, 1), TestReport.read(xml, states));
        assertEquals(TestReport.State.FAILS, states.get("T"));
    }
}
