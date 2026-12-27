package io.mateu.modux.idea;

import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * Finds another project's model on this machine.
 *
 * <p>A reference to another modux project is a coordinate stored in the model and versioned with
 * it (§4.7): a git URL, which is the identity everyone shares, and optionally a path, for a
 * checkout that is not where it would be guessed. Resolving one is I/O and machine-specific, which
 * is exactly why it lives here and not in the applier.
 *
 * <p>Everything reached through this is READ-ONLY, and that is structural rather than a promise:
 * the bridge has no write operation that takes a root, so nothing outside the open model can be
 * written no matter what the editor asks for.
 */
final class ReferencedProjects {

    private ReferencedProjects() {}

    /**
     * Where the referenced model is, or null when it cannot be found.
     *
     * <p>An explicit path wins. Otherwise the checkout is guessed from the repository's name, next
     * to this one — which is where it is while you work on both at once, and which is why the git
     * URL alone is usually enough. Guessing is a derivation: nothing stored, nothing configured,
     * and nothing reaching the network.
     */
    static @Nullable VirtualFile locate(VirtualFile modelRoot, @Nullable String gitUrl,
                                        @Nullable String path) {
        if (modelRoot == null) return null;
        if (isSet(path)) {
            return modelOf(resolve(modelRoot, path.trim()));
        }
        var name = repositoryName(gitUrl);
        if (name == null) return null;
        // The catalog is <repo>/modux or <repo>/.modux (§12.3); modelRoot is that catalog, so its grandparent is
        // where sibling checkouts sit.
        var siblings = modelRoot.getParent() == null ? null : modelRoot.getParent().getParent();
        if (siblings == null) return null;
        if (name.equals(".") || name.equals("..") || name.contains("\\")) return null;
        var sibling = siblings.getFileSystem() == LocalFileSystem.getInstance()
                ? LocalFileSystem.getInstance().refreshAndFindFileByNioFile(siblings.toNioPath().resolve(name))
                : siblings.findChild(name);
        return modelOf(sibling);
    }

    /** The catalog, given a repository root that holds one, or a directory that is one. */
    private static @Nullable VirtualFile modelOf(@Nullable VirtualFile candidate) {
        if (candidate == null || !candidate.isDirectory()) return null;
        // A checkout already in the VFS may have gained its catalog since the last lookup.
        // Refresh just the two possible markers, never the entire repository.
        if (candidate.getFileSystem() == LocalFileSystem.getInstance()) {
            var local = LocalFileSystem.getInstance();
            var root = candidate.toNioPath();
            if (ModuxProject.MODEL_DIR.equals(candidate.getName()))
                local.refreshAndFindFileByNioFile(root.resolve(ModuxProject.PROJECTS_DIR));
            if (ModuxProject.isCatalog(candidate)) return candidate;
            local.refreshAndFindFileByNioFile(root.resolve(ModuxProject.MODEL_DIR).resolve(ModuxProject.PROJECTS_DIR));
            local.refreshAndFindFileByNioFile(root.resolve(ModuxProject.CATALOG_DIR));
        } else if (ModuxProject.isCatalog(candidate)) return candidate;
        return ModuxProject.catalogIn(candidate);
    }

    /**
     * Local references can point to checkouts created outside the IDE. Refresh before lookup.
     * Relative paths on an in-memory or remote file system stay on that file system.
     */
    private static @Nullable VirtualFile resolve(VirtualFile modelRoot, String path) {
        var candidate = path.startsWith("~") ? Path.of(System.getProperty("user.home") + path.substring(1))
                : Path.of(path);
        if (!candidate.isAbsolute()) {
            if (modelRoot.getFileSystem() != LocalFileSystem.getInstance()) return modelRoot.findFileByRelativePath(path);
            candidate = modelRoot.toNioPath().resolve(candidate);
        }
        return LocalFileSystem.getInstance().refreshAndFindFileByNioFile(candidate.normalize());
    }

    /**
     * The repository's name as a directory would be called — {@code .../acme/checkin.git} is
     * {@code checkin}. Mirrors {@code ReferencedProjectEntity.repositoryName}.
     */
    static @Nullable String repositoryName(@Nullable String gitUrl) {
        if (!isSet(gitUrl)) return null;
        var trimmed = gitUrl.trim();
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        if (trimmed.endsWith(".git")) trimmed = trimmed.substring(0, trimmed.length() - 4);
        var separator = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf(':'));
        var name = separator < 0 ? trimmed : trimmed.substring(separator + 1);
        return name.isBlank() ? null : name;
    }

    private static boolean isSet(@Nullable String value) {
        return value != null && !value.isBlank();
    }
}
