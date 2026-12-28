package io.mateu.modux.idea;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorPolicy;
import com.intellij.openapi.fileEditor.FileEditorProvider;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.jcef.JBCefApp;
import org.jetbrains.annotations.NotNull;

/**
 * Offers the graphical editor for a view document ({@code *.modux-view.yaml}, §12).
 *
 * <p>Graphics first (see {@link #getPolicy()}), with the raw YAML still one tab away — a view is a
 * canvas, and reading it as text stays possible on purpose. The catalog itself is not offered here:
 * it is data, and opens as plain YAML.
 *
 * <p>{@link DumbAware}: it needs no index. Without it, a view opened while the IDE indexes showed the
 * YAML, and got the graphical tab twice when the indexing ended.
 */
public final class ModuxFileEditorProvider implements FileEditorProvider, DumbAware {

    static final String TYPE = "modux-model-editor";
    private static final Key<Boolean> JCEF_WARNING = Key.create("modux.jcef.unsupported");

    static boolean browserAvailable(java.util.function.BooleanSupplier supported) {
        try {
            return supported.getAsBoolean();
        } catch (LinkageError unavailable) {
            return false;
        }
    }

    @Override
    public boolean accept(@NotNull Project project, @NotNull VirtualFile file) {
        // The graphical editor opens on a view document (§12), not on the catalog — the catalog is
        // data, and opens as plain YAML.
        if (!ModuxProject.isViewDocument(file)) return false;
        if (browserAvailable(() -> JBCefApp.isSupported())) return true;
        if (project.getUserData(JCEF_WARNING) == null) {
            project.putUserData(JCEF_WARNING, true);
            NotificationGroupManager.getInstance().getNotificationGroup("Modux")
                    .createNotification(ModuxActionSupport.tr(
                            "The graphical editor needs JCEF. Use a JetBrains Runtime with JCEF and the Modux build for this IDE version. YAML editing remains available.",
                            "El editor gráfico necesita JCEF. Usa un JetBrains Runtime con JCEF y la versión de Modux para este IDE. Puedes seguir editando YAML."),
                            NotificationType.WARNING).notify(project);
        }
        return false;
    }

    @Override
    public @NotNull FileEditor createEditor(@NotNull Project project, @NotNull VirtualFile file) {
        return new ModuxFileEditor(project, file);
    }

    @Override
    public @NotNull String getEditorTypeId() {
        return TYPE;
    }

    @Override
    public @NotNull FileEditorPolicy getPolicy() {
        // A view document is a canvas: show the graphical editor first, with the raw YAML still one
        // tab away. (The catalog, by contrast, is data and is not offered here at all.)
        return FileEditorPolicy.PLACE_BEFORE_DEFAULT_EDITOR;
    }
}
