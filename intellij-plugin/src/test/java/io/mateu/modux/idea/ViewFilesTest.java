package io.mateu.modux.idea;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.io.IOException;
import java.util.List;

public class ViewFilesTest extends BasePlatformTestCase {
    private VirtualFile root;

    @Override
    public void setUp() throws Exception {
        super.setUp();
        root = myFixture.getTempDirFixture().findOrCreateDir(".modux").getParent();
    }

    private VirtualFile create(String path) throws IOException {
        return WriteAction.computeAndWait(() -> ViewFiles.create(root, path, null, List.of(), false));
    }

    public void testSameNameAcrossStagesKeepsDistinctStableIdentities() throws Exception {
        var analysis = create("views/sales/orders/01-af/Overview");
        var design = create("views/sales/orders/02-hla/Overview");
        var detail = create("views/sales/orders/03-dt/v1/commands/write/Overview");
        assertEquals("views/sales/orders/01-af/overview.modux-view.yaml", VfsUtil.getRelativePath(analysis, root));
        assertEquals(List.of(analysis, design, detail), ViewFiles.list(root));
        assertFalse(VfsUtil.loadText(analysis).equals(VfsUtil.loadText(design)));
        var content = VfsUtil.loadText(design);
        assertTrue(content.contains("name: \"Overview\""));
        WriteAction.runAndWait(() -> design.rename(this, "renamed.modux-view.yaml"));
        assertEquals(content, VfsUtil.loadText(design));
        assertEquals(ModuxProject.catalogIn(root), ModuxProject.catalogRootFor(detail));
        assertTrue(ViewFiles.belongsTo(root, detail));
    }

    public void testEditorCreationPreservesSelectionAndDoesNotOverwrite() throws Exception {
        var view = WriteAction.computeAndWait(() -> ViewFiles.create(root,
                "views/orders/Name #1", "selection", List.of("part: one", "two"), true));
        var original = VfsUtil.loadText(view);
        assertTrue(original.contains("name: \"Name #1\""));
        assertTrue(original.contains("viewId: \"selection\""));
        assertTrue(original.contains("memberIds: [\"part: one\",\"two\"]"));
        assertEquals(view, WriteAction.computeAndWait(() -> ViewFiles.create(root,
                "views/orders/Name #1", "other", List.of(), true)));
        reject("views/orders/Name #1");
        assertEquals(original, VfsUtil.loadText(view));
    }

    public void testDiscoveryRespectsCatalogBoundariesAndLegacyFiles() throws Exception {
        var fixture = myFixture.getTempDirFixture();
        var legacy = fixture.createFile("docs/archive.context-map.modux-view.yaml", "viewId: legacy");
        var flat = fixture.createFile("plain.modux-view.yaml", "viewId: plain");
        fixture.createFile("generated/other.modux-view.yaml", "");
        fixture.createFile("child/modux/projects/project.yaml", "");
        var other = fixture.createFile("child/views/other.modux-view.yaml", "");
        assertEquals(List.of(legacy, flat), ViewFiles.list(root));
        assertFalse(ViewFiles.belongsTo(root, other));
        assertTrue(ViewFiles.belongsTo(root, legacy));
        reject("child/views/new");
    }

    public void testUnsafeOrInvalidFoldersAreRejectedBeforeWriting() throws Exception {
        for (String invalid : List.of("views/../x", "views//x", "views/.", "/tmp/name", "views/.modux/x",
                "views/hidden/.draft", "views/target/x", "C:\\docs\\view", "views/name\nkey", "views/")) {
            reject(invalid);
        }
        assertNull(root.findChild("views"));
        var file = myFixture.getTempDirFixture().createFile("blocked", "kept");
        reject("blocked/next");
        assertEquals("kept", VfsUtil.loadText(file));
    }

    private void reject(String path) throws Exception {
        try {
            create(path);
            fail("Accepted " + path);
        } catch (IOException expected) {
            assertNotNull(expected.getMessage());
        }
    }
}
