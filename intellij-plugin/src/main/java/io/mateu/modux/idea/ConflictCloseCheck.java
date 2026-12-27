package io.mateu.modux.idea;

import com.google.gson.JsonObject;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFilePreCloseCheck;
import org.jetbrains.annotations.NotNull;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The native close check is per file, while each split canvas has its own pending edits. */
public final class ConflictCloseCheck implements VirtualFilePreCloseCheck {
    private static final Set<Canvas> pending = ConcurrentHashMap.newKeySet();

    @Override public boolean canCloseFile(@NotNull VirtualFile file) {
        for (var canvas : pending) {
            if (canvas.file.equals(file) && !canvas.project.isDisposed()) {
                NotificationGroupManager.getInstance().getNotificationGroup("Modux")
                        .createNotification("Resolve the external changes in the Modux canvas before closing this tab.",
                                NotificationType.WARNING).notify(canvas.project);
                return false;
            }
        }
        return true;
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
