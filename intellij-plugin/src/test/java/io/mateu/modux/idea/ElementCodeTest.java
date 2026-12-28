package io.mateu.modux.idea;

import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.util.List;

/** From an element to its classes and back, by the names the generator gives. */
public class ElementCodeTest extends BasePlatformTestCase {

    private static final String MAIN = "system/lending/lending/src/main/java/com/example/lending/";
    private static final String HAND = "system/lending/lending-custom/src/main/java/com/example/custom/";

    private VirtualFile file(String path, String text) {
        return myFixture.addFileToProject(path, text).getVirtualFile();
    }

    private VirtualFile java(String path) {
        return file(path + ".java", "");
    }

    private VirtualFile element(String type, String id, String name) {
        return file(".modux/" + type + "/" + id + ".yaml", "id: " + id + "\nname: " + name + "\n");
    }

    private String from(VirtualFile source) {
        return String.join(",", ElementCode.elementsOf(getProject(), source).stream().map(ModelElements.Element::id).toList());
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        element("projects", "tools", "Tools");
        element("boundedContexts", "bc", "Lending");
        element("aggregates", "agg-tool", "Tool");
        element("aggregates", "agg-member", "Member");
        element("models", "m-tool", "Tool");
        element("roles", "r-member", "Member");
        element("requirements", "req", "Lend");
        file(".modux/useCases/uc.yaml", "id: uc\nname: LendTool\ntitle: Lend a tool\n");
        // what the generator leaves beside the code has the name of a model, and is none
        file("system/.modux/generated-manifest.json", "{}");
    }

    public void testAClassGoesToItsElement() {
        assertEquals("uc", from(java(MAIN + "application/usecases/lendtool/LendToolUseCase")));
        assertEquals("a use case of a CRUD", "agg-tool", from(java(MAIN + "application/usecases/tool/create/CreateToolUseCase")));
        assertEquals("uc", from(java(MAIN + "infra/in/ui/pages/lendtool/LendToolPage")));
        assertEquals("agg-tool", from(java(MAIN + "domain/aggregates/tool/vo/Status")));
        assertEquals("agg-member", from(java(MAIN + "application/query/dto/MemberRow")));
        assertEquals("bc", from(java(MAIN + "infra/in/ui/menu/LendingMenu")));
        assertEquals("", from(java(MAIN + "application/out/CurrentUser")));
        assertEquals("not a source", "", from(file(MAIN + "tool.txt", "")));
    }

    public void testAHookGoesWhereWhatItImplementsIs() {
        java(MAIN + "domain/aggregates/member/TakeToolMemberOperation");
        java(MAIN + "domain/aggregates/tool/LendMemberToolOperation");
        assertEquals("agg-member", from(java(HAND + "DefaultTakeToolMemberOperation")));
        assertEquals("agg-tool", from(java(HAND + "DefaultLendMemberToolOperation")));
    }

    public void testTwoThatFitEquallyAreBothGiven() {
        element("aggregates", "agg-tool-2", "Tool");
        assertEquals("agg-tool,agg-tool-2", from(java(MAIN + "domain/aggregates/tool/Tool")));
    }

    public void testAnElementGoesToItsClassesTheMainOneFirst() {
        file("system/lending/lending/pom.xml", "");
        java(MAIN + "application/out/ToolRepository");
        java("system/lending/lending/src/test/java/com/example/lending/domain/aggregates/tool/ToolTest");
        java(MAIN + "domain/aggregates/tool/ComeBackToolOperation");
        java(HAND + "DefaultComeBackToolOperation");
        java(MAIN + "domain/aggregates/tool/Tool");
        java(MAIN + "application/usecases/lendtool/LendToolUseCase");
        java("system/lending/lending/target/generated-sources/Tool");
        var tool = ModelElements.of(myFixture.findFileInTempDir(".modux/aggregates/agg-tool.yaml"));
        assertEquals(List.of("Tool", "DefaultComeBackToolOperation", "ComeBackToolOperation", "ToolRepository", "ToolTest"),
                ElementCode.codeOf(getProject(), tool).stream().map(VirtualFile::getNameWithoutExtension).toList());
        var lend = ModelElements.of(myFixture.findFileInTempDir(".modux/useCases/uc.yaml"));
        assertEquals("Lend a tool", lend.name());
        assertEquals(List.of("LendToolUseCase"), ElementCode.codeOf(getProject(), lend).stream().map(VirtualFile::getNameWithoutExtension).toList());
    }

    public void testWholeWordsOnly() {
        assertTrue(ElementCode.contains("LoanRow", "loan"));
        assertTrue(ElementCode.contains("DefaultCloseLoan", "loan"));
        assertFalse(ElementCode.contains("Loaned", "loan"));
        assertFalse(ElementCode.contains("Reloan", "loan"));
        assertTrue(ElementCode.contains("Loan2Row", "loan"));
    }
}
