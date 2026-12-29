package io.mateu.modux.idea;

import com.google.gson.JsonObject;
import com.intellij.ide.impl.TrustedProjects;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/** Only the risk level comes from the page. The IDE chooses the open model and the executable. */
final class Evolution {
    enum Level { LOCAL, COORDINATED, CRITICAL }

    private Evolution() {}

    static String modelName(Path catalog) {
        var name = catalog.getFileName().toString();
        if (!ModuxProject.CATALOG_DIR.equals(name) && !ModuxProject.MODEL_DIR.equals(name))
            throw new IllegalArgumentException("Expected a Modux model");
        return name;
    }

    static Level level(JsonObject request) {
        var value = request.get("level");
        if (!request.keySet().equals(Set.of("op", "level")) || !request.get("op").isJsonPrimitive()
                || !"evolve".equals(request.get("op").getAsString()) || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Expected an Evolve request with a risk level");
        return switch (value.getAsString()) {
            case "LOCAL" -> Level.LOCAL;
            case "COORDINATED" -> Level.COORDINATED;
            case "CRITICAL" -> Level.CRITICAL;
            default -> throw new IllegalArgumentException("Unknown Evolve risk level");
        };
    }

    // 251 has isTrusted(Project). Its replacement isProjectTrusted(Project) starts in 252.
    @SuppressWarnings("deprecation")
    static boolean available(Project project, @Nullable VirtualFile catalog) {
        var base = project.getBasePath();
        return base != null && catalog != null && catalog.isValid() && catalog.isInLocalFileSystem()
                && TrustedProjects.isTrusted(project)
                && insideProject(Path.of(base), catalog.toNioPath());
    }

    /** Check the module, including other canvases. Never save unrelated work on the user's behalf. */
    static boolean unsaved(Project project, VirtualFile catalog) {
        var documents = FileDocumentManager.getInstance();
        var dir = catalog.getParent();
        for (var document : documents.getUnsavedDocuments()) {
            var file = documents.getFile(document);
            if (file != null && VfsUtilCore.isAncestor(dir, file, false)) return true;
        }
        for (var editor : FileEditorManager.getInstance(project).getAllEditors()) {
            if (editor instanceof ModuxFileEditor canvas && canvas.isModified()
                    && (catalog.equals(canvas.modelRoot()) || VfsUtilCore.isAncestor(dir, canvas.getFile(), false))) return true;
        }
        return false;
    }

    /** A view can be opened outside a trusted project, including below an unrelated parent POM. */
    static boolean insideProject(Path base, Path catalog) {
        try {
            var root = base.toRealPath();
            var dir = catalog.getParent();
            if (dir == null || !dir.toRealPath().startsWith(root) || !Files.isDirectory(catalog)
                    || !catalog.toRealPath().startsWith(root)) return false;
            var pom = dir.resolve("pom.xml");
            var wrapper = dir.resolve(SystemInfo.isWindows ? "mvnw.cmd" : "mvnw");
            return Files.isRegularFile(pom) && pom.toRealPath().startsWith(root)
                    && (!Files.isExecutable(wrapper) || Files.isRegularFile(wrapper) && wrapper.toRealPath().startsWith(root));
        } catch (IOException e) {
            return false;
        }
    }
}
