package io.mateu.modux.idea;

import com.google.gson.JsonObject;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectCloseHandler;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFilePreCloseCheck;
import org.jetbrains.annotations.NotNull;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The native close check is per file, while each split canvas has its own pending edits.
 * Closing the project or the IDE does not ask file by file: it asks {@link ProjectCloseHandler}.
 */
public final class ConflictCloseCheck implements VirtualFilePreCloseCheck, ProjectCloseHandler {
    private static final Set<Canvas> pending = ConcurrentHashMap.newKeySet();

    @Override public boolean canCloseFile(@NotNull VirtualFile file) {
        for (var canvas : pending) {
            if (canvas.file.equals(file) && !canvas.project.isDisposed()) {
                warn(canvas, "this tab");
                return false;
            }
        }
        return true;
    }

    @Override public boolean canClose(@NotNull Project project) {
        for (var canvas : pending) {
            if (canvas.project.equals(project) && !project.isDisposed()) {
                warn(canvas, "the project");
                return false;
            }
        }
        return true;
    }

    private static void warn(Canvas canvas, String closing) {
        NotificationGroupManager.getInstance().getNotificationGroup("Modux")
                .createNotification("Resolve the external changes in the Modux canvas of " + canvas.file.getName()
                        + " before closing " + closing + ".", NotificationType.WARNING).notify(canvas.project);
    }

    static final class Canvas implements Disposable {
        private final Project project;
        private final VirtualFile file;
        private boolean disposed;
        private boolean modified;

        Canvas(Project project, VirtualFile file) {
            this.project = project;
            this.file = file;
        }

        synchronized boolean update(JsonObject request) {
            if (disposed) return false;
            modified = request.has("modified") && request.get("modified").getAsBoolean();
            if (modified && request.has("conflict") && request.get("conflict").getAsBoolean()) pending.add(this);
            else pending.remove(this);
            return modified;
        }

        synchronized boolean canSave() {
            return !disposed && modified && !pending.contains(this);
        }

        @Override public synchronized void dispose() {
            disposed = true;
            pending.remove(this);
        }
    }
}
