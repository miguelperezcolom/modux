package io.mateu.modux.idea;

import com.google.gson.Gson;
import com.intellij.openapi.vfs.VFileProperty;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileVisitor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Shared file rules for New → Modux View, the editor bridge and view navigation. */
final class ViewFiles {
    private static final Gson JSON = new Gson();
    private static final Set<String> IGNORED = Set.of("node_modules", "target", "build", "generated");

    private ViewFiles() {}

    private static boolean ignored(String name) {
        return name.startsWith(".") || IGNORED.contains(name.toLowerCase(Locale.ROOT));
    }

    private static boolean folder(VirtualFile dir) {
        return dir.isDirectory() && !dir.is(VFileProperty.SYMLINK) && !ignored(dir.getName())
                && !ModuxProject.isCatalog(dir) && ModuxProject.catalogIn(dir) == null;
    }

    static boolean belongsTo(VirtualFile root, VirtualFile file) {
        if (root == null || !ModuxProject.isViewDocument(file) || file.is(VFileProperty.SYMLINK)) return false;
        for (var dir = file.getParent(); dir != null; dir = dir.getParent()) {
            if (dir.equals(root)) return true;
            if (!folder(dir)) return false;
        }
        return false;
    }

    static List<VirtualFile> list(VirtualFile root) {
        var views = new ArrayList<VirtualFile>();
        VfsUtil.visitChildrenRecursively(root, new VirtualFileVisitor<Void>(VirtualFileVisitor.NO_FOLLOW_SYMLINKS) {
            @Override
            public boolean visitFile(VirtualFile file) {
                if (file.isDirectory()) return file.equals(root) || folder(file);
                if (ModuxProject.isViewDocument(file) && !file.is(VFileProperty.SYMLINK)) views.add(file);
                return false;
            }
        });
        views.sort(Comparator.comparing(VirtualFile::getPath));
        return views;
    }

    /** Validate all components before writing. Only the title becomes a slug. */
    private static String[] parts(String relative) throws IOException {
        var parts = relative.strip().split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            var part = parts[i];
            if (part.isBlank() || !part.equals(part.strip()) || part.startsWith(".") || part.endsWith(".")
                    || part.matches(".*[\\\\:*?\"<>|].*") || part.chars().anyMatch(Character::isISOControl)
                    || (i < parts.length - 1 && ignored(part))) {
                throw new IOException("Use a relative view name with / between folders.");
            }
        }
        return parts;
    }

    /** Called within a single IDE write command. UUIDs stay with their document when it moves. */
    static VirtualFile create(VirtualFile base, String relative, String requestedId, List<String> members,
                              boolean openExisting) throws IOException {
        return create(base, relative, requestedId, members, openExisting, null);
    }

    /** {@code written}: what the new view says, when it is already known; an existing view keeps what it has. */
    static VirtualFile create(VirtualFile base, String relative, String requestedId, List<String> members,
                              boolean openExisting, String written) throws IOException {
        var path = parts(relative);
        var title = path[path.length - 1];
        var filename = ModuxProject.viewFileName(ModuxActionSupport.slug(title));
        var catalog = ModuxProject.catalogRootFor(base);
        var root = catalog == null ? base : catalog.getParent();
        for (var parent = base; !parent.equals(root); parent = parent.getParent()) {
            if (!folder(parent)) throw new IOException("Choose a folder beside the model catalog.");
        }
        var dir = base;
        for (int i = 0; i < path.length - 1; i++) {
            var next = dir.findChild(path[i]);
            if (next == null) next = dir.createChildDirectory(ViewFiles.class, path[i]);
            if (!folder(next)) throw new IOException("Unavailable view folder: " + path[i]);
            dir = next;
        }
        var existing = dir.findChild(filename);
        if (existing != null) {
            if (openExisting && belongsTo(root, existing)) return existing;
            throw new IOException("View already exists: " + existing.getPath());
        }
        var id = requestedId == null ? UUID.randomUUID().toString() : requestedId;
        var content = written != null && !written.isBlank() ? written : "viewId: " + JSON.toJson(id) + "\nname: " + JSON.toJson(title)
                + "\nmemberIds: " + JSON.toJson(members) + "\ngeometry:\n  nodes: {}\n  edges: {}\n";
        var file = dir.createChildData(ViewFiles.class, filename);
        file.setBinaryContent(content.getBytes(StandardCharsets.UTF_8));
        return file;
    }
}
