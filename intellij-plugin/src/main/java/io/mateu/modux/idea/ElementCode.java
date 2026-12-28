package io.mateu.modux.idea;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.search.FilenameIndex;
import com.intellij.psi.search.GlobalSearchScope;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which class comes from which element. The generator writes it in the names: a use case has its
 * folder ({@code usecases/lendtool}), an aggregate too ({@code aggregates/member}), and the rest
 * carry the name of their element ({@code LoanQueryService}). When two elements fit equally well
 * both are given, and the person chooses.
 */
final class ElementCode {

    /** The elements that become code, the likeliest first: an aggregate and its model share a name. */
    static final List<String> CODED = List.of("useCases", "aggregates", "workflows", "sagas", "processes", "domainServices",
            "readModels", "projections", "queryServices", "gateways", "integrationEvents", "domainEvents", "applicationEvents",
            "scheduledTriggers", "subscriptions", "entities", "valueObjects", "codeTables", "enums", "pages", "models",
            "uiAdapters", "boundedContexts");
    /** The folders of the generated code whose subfolders are named after an element. */
    private static final Set<String> NAMED_AFTER = Set.of("usecases", "aggregates", "pages");
    private static final Set<String> BUILT = Set.of("target", "build", "out", "node_modules");

    private ElementCode() {}

    /** The model whose code {@code file} is part of. The generated code has a {@code .modux} too, without a model. */
    static @Nullable VirtualFile modelOf(VirtualFile file) {
        return modelIn(file.getParent());
    }

    /** The model of what is in {@code folder}. */
    static @Nullable VirtualFile modelIn(@Nullable VirtualFile folder) {
        for (var dir = folder; dir != null; dir = dir.getParent()) {
            var catalog = ModuxProject.catalogIn(dir);
            if (catalog != null && catalog.findChild(ModuxProject.PROJECTS_DIR) != null) return catalog;
        }
        return null;
    }

    static boolean isSource(@Nullable VirtualFile file) {
        return file != null && !file.isDirectory() && "java".equals(file.getExtension());
    }

    /** The elements {@code file} comes from: none, one, or several that fit equally well. The YAML of one is that one. */
    static List<ModelElements.Element> elementsOf(Project project, VirtualFile file) {
        if (file != null && ModelElements.of(file) != null) return List.of(ModelElements.of(file)); // its own YAML
        var catalog = isSource(file) ? modelOf(file) : null;
        return catalog == null ? List.of() : elementsOf(project, file, elements(catalog));
    }

    private static List<ModelElements.Element> elementsOf(Project project, VirtualFile file, List<ModelElements.Element> elements) {
        var folders = folders(file);
        // a hook written by hand is beside the others; what it implements is in the folder of its element
        if (folders.isEmpty() && file.getName().startsWith("Default")) {
            var implemented = FilenameIndex.getVirtualFilesByName(file.getName().substring("Default".length()), GlobalSearchScope.projectScope(project))
                    .stream().filter(other -> !built(other) && java.util.Objects.equals(modelOf(other), modelOf(file))).findFirst();
            if (implemented.isPresent()) folders = folders(implemented.get());
        }
        for (var folder : folders) {
            var found = likeliest(elements.stream().filter(e -> folder.equals(key(e.code()))).toList());
            if (!found.isEmpty()) return found;
        }
        var name = file.getNameWithoutExtension();
        var longest = 0;
        var best = new ArrayList<ModelElements.Element>();
        for (var element : elements) {
            var length = key(element.code()).length();
            if (length < Math.max(longest, 1) || !contains(name, key(element.code()))) continue;
            if (length > longest) best.clear();
            longest = length;
            best.add(element);
        }
        return likeliest(best);
    }

    /** The classes that come from {@code element}: its own first, then what is written by hand, the rest, and the tests. */
    static List<VirtualFile> codeOf(Project project, ModelElements.Element element) {
        var catalog = element.file().getParent().getParent();
        var elements = elements(catalog);
        var key = key(element.code());
        var root = catalog.getParent();
        return FilenameIndex.getAllFilesByExt(project, "java", GlobalSearchScope.projectScope(project)).stream()
                .filter(file -> VfsUtilCore.isAncestor(root, file, true) && !built(file) && catalog.equals(modelOf(file)))
                .filter(file -> file.getName().startsWith("Default") || key(file.getPath()).contains(key))
                .filter(file -> elementsOf(project, file, elements).stream().anyMatch(e -> e.file().equals(element.file())))
                .sorted(Comparator.comparingInt((VirtualFile file) -> rank(file, key)).thenComparing(VirtualFile::getName).thenComparing(VirtualFile::getPath))
                .toList();
    }

    private static int rank(VirtualFile file, String key) {
        var name = key(file.getNameWithoutExtension());
        if (file.getPath().contains("/src/test/")) return 3;
        return name.equals(key) || name.equals(key + "usecase") ? 0 : byHand(file) ? 1 : 2;
    }

    /** In the module of the code written by hand, which generating again does not touch. */
    static boolean byHand(VirtualFile file) {
        return file.getPath().contains("-custom/src/");
    }

    private static boolean built(VirtualFile file) {
        for (var dir = file.getParent(); dir != null; dir = dir.getParent())
            if (BUILT.contains(dir.getName()) && dir.getParent() != null && dir.getParent().findChild("pom.xml") != null) return true;
        return false;
    }

    /** The folders of {@code file} named after an element, the nearest first. */
    private static List<String> folders(VirtualFile file) {
        var found = new ArrayList<String>();
        for (var dir = file.getParent(); dir != null; dir = dir.getParent()) {
            if (NAMED_AFTER.contains(dir.getName())) return found;
            found.add(dir.getName());
        }
        return List.of();
    }

    private static List<ModelElements.Element> elements(VirtualFile catalog) {
        var found = new ArrayList<ModelElements.Element>();
        for (var type : CODED) {
            var bucket = catalog.findChild(type);
            if (bucket == null) continue;
            for (var file : bucket.getChildren()) {
                var element = ModelElements.of(file);
                if (element != null) found.add(element);
            }
        }
        return found;
    }

    /** Of those that fit, the ones of the first type of {@link #CODED}. */
    private static List<ModelElements.Element> likeliest(List<ModelElements.Element> fit) {
        if (fit.isEmpty()) return fit;
        var first = fit.stream().mapToInt(e -> CODED.indexOf(e.type())).min().orElseThrow();
        return fit.stream().filter(e -> CODED.indexOf(e.type()) == first).toList();
    }

    static String key(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{Nd}]", "");
    }

    /** Whether {@code name} has {@code key} as whole words: «LoanRow» has «loan», «Loaned» does not. */
    static boolean contains(String name, String key) {
        var words = name.replaceAll("[^\\p{L}\\p{Nd}]", "");
        var lower = words.toLowerCase(Locale.ROOT);
        for (var at = lower.indexOf(key); at >= 0; at = lower.indexOf(key, at + 1)) {
            var end = at + key.length();
            if ((at == 0 || Character.isUpperCase(words.charAt(at))) && (end == words.length() || !Character.isLowerCase(words.charAt(end)))) return true;
        }
        return false;
    }

    /** Where a class is, short enough for a list. */
    static String place(Project project, VirtualFile file) {
        var root = ProjectFileIndex.getInstance(project).getContentRootForFile(file);
        var path = root == null ? file.getParent().getPath() : String.valueOf(VfsUtilCore.getRelativePath(file.getParent(), root));
        return path.replaceFirst("src/(main|test)/java/.*?(?=/(application|domain|infra|custom|e2e)(/|$))", "…");
    }
}
