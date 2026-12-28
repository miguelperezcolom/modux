package io.mateu.modux.idea;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;

/** One dialog asks for everything, and what it offers depends on what the folder has. */
public class StarterDialogTest extends BasePlatformTestCase {

    private StarterDialog dialog(boolean canAddPom) {
        var dialog = new StarterDialog(getProject(), "trip-planner", canAddPom, true);
        com.intellij.openapi.util.Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        return dialog;
    }

    public void testAcceptingItAsItIsGivesAProjectThatRunsAndAView() {
        var dialog = dialog(true);
        assertTrue(dialog.addPom());
        assertTrue(dialog.openView());
        assertEquals("trip-planner", dialog.projectName());
        assertEquals("com.example.tripplanner", dialog.packageName());
        assertNull(dialog.doValidate());
    }

    public void testBothCanBeLeftOut() {
        var dialog = dialog(true);
        dialog.choose(false, false);
        assertFalse(dialog.addPom());
        assertFalse(dialog.openView());
        assertFalse(dialog.formatJava());
    }

    public void testThePomThatIsThereIsKept() {
        assertFalse(dialog(false).addPom());
        assertTrue(dialog(false).openView());
    }
}
