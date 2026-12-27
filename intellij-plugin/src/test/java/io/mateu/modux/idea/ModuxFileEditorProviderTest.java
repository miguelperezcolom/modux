package io.mateu.modux.idea;

import junit.framework.TestCase;

public class ModuxFileEditorProviderTest extends TestCase {
    public void testBrowserRuntimeAndMissingModule() {
        assertTrue(ModuxFileEditorProvider.browserAvailable(() -> true));
        assertFalse(ModuxFileEditorProvider.browserAvailable(() -> false));
        assertFalse(ModuxFileEditorProvider.browserAvailable(() -> {
            throw new NoClassDefFoundError("com/intellij/ui/jcef/JBCefApp");
        }));
    }
}
