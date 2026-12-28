package io.mateu.modux.idea;

import com.intellij.analysis.problemsView.ProblemsCollector;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

/** What the check finds is listed in the Problems window, by the name of its element. */
public class ModelProblemsTest extends BasePlatformTestCase {

    private VirtualFile file(String path, String text) {
        return myFixture.addFileToProject(path, text).getVirtualFile();
    }

    private static String finding(String severity, String id, String name, String message) {
        return "{\"ruleId\":\"r\",\"severity\":\"" + severity + "\",\"elementId\":\"" + id + "\",\"elementName\":\"" + name + "\",\"message\":\"" + message + "\"}";
    }

    private static String report(String... findings) {
        return "{\"findings\":[" + String.join(",", findings) + "]}";
    }

    private static java.util.Set<String> texts(ProblemsCollector collector) {
        assertEquals("the window lists nothing without a file", 0, collector.getOtherProblemCount());
        return collector.getProblemFiles().stream().flatMap(file -> collector.getFileProblems(file).stream()).map(p -> p.getText()).collect(java.util.stream.Collectors.toSet());
    }

    public void testAnIdGivesWayToTheName() {
        file(".modux/projects/p.yaml", "id: p\nname: Tools\n");
        var use = file(".modux/useCases/uc.yaml", "id: uc\nname: LendTool\ntitle: Lend a tool\n");
        var found = ModelProblems.of(getProject()).read(use.getParent().getParent(), report(finding("WARNING", "p", "Tools", "b"), finding("ERROR", "uc", "uc", "a")));
        assertEquals(java.util.List.of("Tools: b", "Lend a tool: a"), found.stream().map(ModelProblems.Found::getText).toList());
    }

    public void testListsWhatIsWrongWhereItIsAndTheNextCheckReplacesIt() {
        file(".modux/projects/p.yaml", "id: p\nname: Tools\n");
        var tool = file(".modux/aggregates/agg-tool.yaml", "id: agg-tool\nname: Tool\noperations:\n  - id: op-lend\n    name: lend\n");
        var catalog = tool.getParent().getParent();
        var collector = ProblemsCollector.getInstance(getProject());
        var problems = ModelProblems.of(getProject());

        problems.replace(catalog, report(finding("ERROR", "agg-tool", "Tool", "no fields"), finding("WARNING", "op-lend", "lend", "does nothing"),
                finding("INFO", "agg-tool", "Tool", "an idea"), finding("WARNING", "derived", "Derived", "is nowhere")));
        assertEquals(java.util.Set.of("Tool: no fields", "lend: does nothing", "Derived: is nowhere"), texts(collector));
        assertFalse(problems.none(catalog));

        problems.replace(catalog, report(finding("WARNING", "op-lend", "lend", "does nothing")));
        assertEquals(java.util.Set.of("lend: does nothing"), texts(collector));

        problems.replace(catalog, null);
        assertEquals("a check that failed says nothing", java.util.Set.of(), texts(collector));
        assertTrue(problems.none(catalog));
    }

    public void testKnowsWhatToSelect() {
        file(".modux/projects/p.yaml", "id: p\nname: Tools\n");
        var tool = file(".modux/aggregates/agg-tool.yaml", "id: agg-tool\nname: Tool\noperations:\n  - id: op-lend\n    name: lend\n");
        // a reference to the operation is not the operation
        file(".modux/useCases/uc.yaml", "id: uc\nname: Lend\nsteps:\n  - id: s\n    operationId: op-lend\n");
        var found = ModelProblems.of(getProject()).read(tool.getParent().getParent(), report(finding("WARNING", "op-lend", "lend", "x"))).getFirst();
        assertEquals("op-lend", found.id());
        assertEquals("agg-tool", found.element().id());
        assertEquals("agg-tool", ElementCode.elementsOf(getProject(), tool).getFirst().id());
    }
}
