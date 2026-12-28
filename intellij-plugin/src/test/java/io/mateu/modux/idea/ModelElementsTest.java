package io.mateu.modux.idea;

import com.intellij.navigation.NavigationItem;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.util.indexing.FindSymbolParameters;

import java.util.ArrayList;
import java.util.List;

/** Search Everywhere finds the elements of the model by name, and knows which view shows them. */
public class ModelElementsTest extends BasePlatformTestCase {

    private VirtualFile file(String path, String text) {
        return myFixture.addFileToProject(path, text).getVirtualFile();
    }

    public void testFindsAnElementByItsNameAndSaysWhatItIs() {
        file(".modux/useCases/uc-lend.yaml", "id: uc-lend\nname: LendTool\ntitle: \"Lend a tool\"\nsteps:\n  - id: s\n    name: Inside\n");
        file(".modux/relationships/r.yaml", "id: r\nname: A line\n");
        file("other/config.yaml", "id: x\nname: Not of a model\n");
        file(".modux/aggregates/broken.yaml", "nothing: here\n");
        var search = new ElementSearch();
        var names = new ArrayList<String>();
        search.processNames(names::add, GlobalSearchScope.projectScope(getProject()), null);
        assertEquals(List.of("Lend a tool"), names);

        var found = new ArrayList<NavigationItem>();
        search.processElementsWithName("Lend a tool", found::add, FindSymbolParameters.simple(getProject(), false));
        assertEquals(1, found.size());
        assertEquals("Use case", found.getFirst().getPresentation().getLocationString());
    }

    public void testANewNameIsFoundAtOnce() throws Exception {
        var tool = file(".modux/aggregates/agg-tool.yaml", "id: agg-tool\nname: Tool\n");
        assertEquals("Tool", ModelElements.of(tool).name());
        WriteAction.runAndWait(() -> VfsUtil.saveText(tool, "id: agg-tool\nname: Device\n"));
        assertEquals("Device", ModelElements.of(tool).name());
    }

    public void testTheViewIsOneThatHasItAndRatherAnOpenOne() {
        var tool = ModelElements.of(file(".modux/aggregates/agg-tool.yaml", "id: agg-tool\nname: Tool\n"));
        assertNull("no view: its YAML", ModelElements.viewOf(tool, List.of()));
        var a = file("a.modux-view.yaml", "viewId: a\nmemberIds:\n  - agg-tool-box\n");
        assertEquals("none has it: its catalog lists it", a, ModelElements.viewOf(tool, List.of()));
        var b = file("b.modux-view.yaml", "viewId: b\nmemberIds:\n  - agg-tool\n");
        var c = file("docs/c.modux-view.yaml", "viewId: c\nmemberIds: [\"agg-tool\"]\n");
        assertEquals(b, ModelElements.viewOf(tool, List.of(a)));
        assertEquals(c, ModelElements.viewOf(tool, List.of(c)));
    }

    public void testReadsNamesAndKindsAsPeopleWriteThem() {
        assertEquals("It's", ModelElements.plain("'It''s'"));
        assertEquals("Say \"hi\"", ModelElements.plain("\"Say \\\"hi\\\"\""));
        assertEquals("Loan", ModelElements.plain("Loan # the act"));
        assertEquals("", ModelElements.plain("null"));
        assertEquals("Functional analysis", ModelElements.kind("functionalAnalyses"));
        assertEquals("Content store", ModelElements.kind("contentStores"));
        assertEquals("Story", ModelElements.kind("stories"));
        assertEquals("Process", ModelElements.kind("processes"));
        assertEquals("Aggregate", ModelElements.kind("aggregates"));
        assertEquals("UI adapter", ModelElements.kind("uiAdapters"));
    }
}
