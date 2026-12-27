package io.mateu.modux.idea;

import com.google.gson.JsonObject;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VirtualFilePreCloseCheck;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

public class ConflictCloseCheckTest extends BasePlatformTestCase {
    public void testNativeCheckTracksEachCanvasEvenWhenModifiedDoesNotChange() {
        var check = VirtualFilePreCloseCheck.Companion.getEP_NAME().findExtensionOrFail(ConflictCloseCheck.class);
        var file = myFixture.addFileToProject("one.modux-view.yaml", "").getVirtualFile();
        var other = myFixture.addFileToProject("two.modux-view.yaml", "").getVirtualFile();
        var first = new ConflictCloseCheck.Canvas(getProject(), file);
        var split = new ConflictCloseCheck.Canvas(getProject(), file);
        Disposer.register(getTestRootDisposable(), first);
        Disposer.register(getTestRootDisposable(), split);
        var message = new JsonObject();
        message.addProperty("modified", true);
        assertTrue(first.update(message)); // Older clients omit conflict.
        assertTrue(first.canSave());
        assertTrue(check.canCloseFile(file));
        message.addProperty("conflict", true);
        assertTrue(first.update(message));
        assertFalse(first.canSave());
        assertFalse(check.canCloseFile(file));
        assertTrue(check.canCloseFile(other));
        // the project and the IDE ask here, and never file by file
        var project = new com.intellij.openapi.extensions.ExtensionPointName<com.intellij.openapi.project.ProjectCloseHandler>("com.intellij.projectCloseHandler")
                .findExtensionOrFail(ConflictCloseCheck.class);
        assertFalse(project.canClose(getProject()));
        split.update(message);
        message.addProperty("conflict", false);
        first.update(message);
        assertTrue(first.canSave());
        assertFalse(check.canCloseFile(file));
        Disposer.dispose(split);
        message.addProperty("conflict", true);
        assertFalse(split.update(message)); // Late JCEF callback after disposal.
        assertTrue(check.canCloseFile(file));
        first.update(message);
        message.addProperty("modified", false);
        assertFalse(first.update(message));
        assertFalse(first.canSave());
        assertTrue(check.canCloseFile(file));
        assertTrue(project.canClose(getProject()));
    }
}
