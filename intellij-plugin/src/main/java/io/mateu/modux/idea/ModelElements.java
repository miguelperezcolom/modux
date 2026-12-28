package io.mateu.modux.idea;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The elements of a model, as Search Everywhere needs them: what each is called, what it is, and
 * the view that shows it. Only the first level of each file is read; the model itself is the
 * editor's business.
 */
final class ModelElements {

    /** An element: {@code code} is its name in the code, {@code type} its folder in the catalog ({@code useCases}). */
    record Element(String id, String name, String code, String type, VirtualFile file) {}

    private record Read(long stamp, Element element) {}

    private static final Key<Read> READ = Key.create("modux.element");
    private static final Logger LOG = Logger.getInstance(ModelElements.class);
    /** What nobody looks for by name: lines between elements, and where they are drawn. */
    private static final Set<String> NOT_SEARCHED = Set.of("archimateRelations", "relationships", "diagrams", "changes");
    private static final Pattern FIELD = Pattern.compile("(?m)^(id|name|title):[ \\t]*(\\S.*?)[ \\t]*$");

    private ModelElements() {}

    /** The element {@code file} holds, when it is a file of a catalog and says what it is called. */
    static @Nullable Element of(VirtualFile file) {
        var bucket = file.getParent();
        if (bucket == null || file.isDirectory() || !ModuxProject.isCatalog(bucket.getParent())
                || NOT_SEARCHED.contains(bucket.getName())) return null;
        var read = file.getUserData(READ);
        if (read == null || read.stamp != file.getModificationStamp()) {
            read = new Read(file.getModificationStamp(), read(file, bucket.getName()));
            file.putUserData(READ, read);
        }
        return read.element;
    }

    private static @Nullable Element read(VirtualFile file, String type) {
        String id = null, name = null, title = null;
        try {
            var fields = FIELD.matcher(VfsUtil.loadText(file));
            while (fields.find()) {
                var value = plain(fields.group(2));
                switch (fields.group(1)) {
                    case "id" -> id = value;
                    case "name" -> name = value;
                    default -> title = value;
                }
            }
        } catch (IOException e) {
            LOG.warn("modux: could not read " + file.getPath(), e);
        }
        var called = title == null || title.isBlank() ? name : title;
        return id == null || id.isBlank() || called == null || called.isBlank() ? null : new Element(id, called, name == null || name.isBlank() ? called : name, type, file);
    }

    /** The text of a one-line YAML value. */
    static String plain(String value) {
        if (value.length() > 1 && value.startsWith("\"") && value.endsWith("\""))
            return value.substring(1, value.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        if (value.length() > 1 && value.startsWith("'") && value.endsWith("'"))
            return value.substring(1, value.length() - 1).replace("''", "'");
        var comment = value.indexOf(" #");
        var text = comment < 0 ? value : value.substring(0, comment).stripTrailing();
        return "null".equals(text) || "~".equals(text) || "|".equals(text) || ">".equals(text) ? "" : text;
    }

    /** What a folder of the catalog holds, for a person: {@code useCases} is «Use case». */
    static String kind(String type) {
        var words = type.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        if (words.equals("hlas")) return "HLA";
        var one = words.endsWith("analyses") ? words.replaceFirst("es$", "is")
                : words.endsWith("ies") ? words.replaceFirst("ies$", "y")
                : words.matches(".*(ss|x|ch|sh)es") ? words.replaceFirst("es$", "")
                : words.replaceFirst("s$", "");
        one = one.replaceAll("\\b(api|ui|bff|acl|url|mcp|rag|ai|dns)\\b", "\u0001$1");
        var out = new StringBuilder();
        for (var word : one.split(" ")) out.append(out.isEmpty() ? "" : " ").append(word.startsWith("\u0001") ? word.substring(1).toUpperCase(Locale.ROOT) : word);
        return out.substring(0, 1).toUpperCase(Locale.ROOT) + out.substring(1);
    }

    /**
     * The view to open for {@code element}: one that has it, better if it is among {@code open};
     * else any of its model, whose catalog lists it. Null when the model has no view.
     */
    static @Nullable VirtualFile viewOf(Element element, List<VirtualFile> open) {
        var catalog = element.file().getParent().getParent();
        var views = ViewFiles.list(catalog.getParent()).stream()
                .filter(view -> catalog.equals(ModuxProject.catalogRootFor(view)))
                .sorted(java.util.Comparator.comparing(view -> !open.contains(view))).toList();
        var token = Pattern.compile("(?<![\\w-])" + Pattern.quote(element.id()) + "(?![\\w-])");
        for (var view : views) {
            try {
                if (token.matcher(VfsUtil.loadText(view)).find()) return view;
            } catch (IOException e) {
                LOG.warn("modux: could not read the view " + view.getPath(), e);
            }
        }
        return views.isEmpty() ? null : views.getFirst();
    }
}
