package io.mateu.modux.idea;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.openapi.vfs.newvfs.BulkFileListener;
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent;
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent;
import com.intellij.util.SingleAlarm;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Coalesce refresh batches (for example a checkout) and leave saves by the canvas to its own bus. */
final class CatalogRefresh {
    private CatalogRefresh() {}

    static void watch(VirtualFile catalog, Disposable owner, Runnable reload) {
        var alarm = new SingleAlarm(reload, 200, owner);
        ApplicationManager.getApplication().getMessageBus().connect(owner).subscribe(
                VirtualFileManager.VFS_CHANGES, new BulkFileListener() {
                    @Override public void after(@NotNull List<? extends VFileEvent> events) {
                        if (events.stream().anyMatch(event -> affects(catalog, event))) alarm.cancelAndRequest();
                    }
                });
    }

    static boolean affects(VirtualFile catalog, VFileEvent event) {
        if (catalog.getFileSystem() != event.getFileSystem() || !event.isFromRefresh() && !event.isFromSave()) return false;
        if (event instanceof VFilePropertyChangeEvent change && !VirtualFile.PROP_NAME.equals(change.getPropertyName()))
            return false;
        String prefix = catalog.getPath() + "/";
        if (relevant(prefix, event.getPath(), event)) return true;
        if (event instanceof VFileMoveEvent move)
            return relevant(prefix, move.getOldPath(), event) || relevant(prefix, move.getNewPath(), event);
        if (event instanceof VFilePropertyChangeEvent rename)
            return relevant(prefix, rename.getOldPath(), event) || relevant(prefix, rename.getNewPath(), event);
        return false;
    }

    private static boolean relevant(String prefix, String path, VFileEvent event) {
        if (!path.startsWith(prefix) || path.endsWith(ModuxProject.VIEW_SUFFIX)) return false;
        if (path.endsWith(".yaml") || path.endsWith(".yml")) return true;
        // A newly discovered directory may be the only event for a whole bucket of new YAML files.
        if (event instanceof VFileCreateEvent create) return create.isDirectory();
        var file = event.getFile();
        return file != null && file.isDirectory();
    }
}
