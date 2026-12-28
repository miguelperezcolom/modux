package io.mateu.modux.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.analysis.problemsView.FileProblem;
import com.intellij.analysis.problemsView.ProblemsCollector;
import com.intellij.analysis.problemsView.ProblemsProvider;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.pom.Navigatable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What {@code modux:validate} found, in the Problems window of the IDE (Project Errors). Opening one
 * selects its element in a view. They are all under the file of the project, by the name of their
 * element: the file of an element is often called after a number, and the window does not list what
 * has no file. Advice is left to the editor: it is not a problem.
 */
@Service(Service.Level.PROJECT)
public final class ModelProblems implements ProblemsProvider {

    private static final Logger LOG = Logger.getInstance(ModelProblems.class);

    private final Project project;
    /** What is listed of each catalog, by its path: the next check replaces it. */
    private final Map<String, List<Found>> listed = new HashMap<>();

    public ModelProblems(Project project) {
        this.project = project;
    }

    static ModelProblems of(Project project) {
        return project.getService(ModelProblems.class);
    }

    @Override
    public @NotNull Project getProject() {
        return project;
    }

    /** Replaces what is listed of {@code catalog}. Without a report nothing is known, so nothing is listed. */
    synchronized void replace(VirtualFile catalog, @Nullable String report) {
        var collector = ProblemsCollector.getInstance(project);
        var before = listed.remove(catalog.getPath());
        if (before != null) before.forEach(collector::problemDisappeared);
        var now = report == null ? List.<Found>of() : read(catalog, report);
        if (now.isEmpty()) return;
        listed.put(catalog.getPath(), now);
        now.forEach(collector::problemAppeared);
    }

    synchronized boolean none(VirtualFile catalog) {
        return !listed.containsKey(catalog.getPath());
    }

    List<Found> read(VirtualFile catalog, String report) {
        var found = new ArrayList<Found>();
        var file = projectFile(catalog);
        if (file == null) return found;
        for (var item : JsonParser.parseString(report).getAsJsonObject().getAsJsonArray("findings")) {
            var finding = item.getAsJsonObject();
            var severity = text(finding, "severity");
            if (!"ERROR".equals(severity) && !"WARNING".equals(severity)) continue;
            var id = text(finding, "elementId");
            var element = id == null ? null : elementOf(catalog, id);
            var name = text(finding, "elementName");
            if (name == null || name.equals(id)) name = element != null && element.id().equals(id) ? element.name() : id;
            var problem = new Found(this, file, (name == null ? "" : name + ": ") + text(finding, "message"), text(finding, "ruleId"),
                    "ERROR".equals(severity), element, id);
            if (!found.contains(problem)) found.add(problem);
        }
        return found;
    }

    /** The element with this id; or the one that has it inside, as an aggregate has its operations. */
    private static @Nullable ModelElements.Element elementOf(VirtualFile catalog, String id) {
        ModelElements.Element holder = null;
        var inside = Pattern.compile("(?m)^[ \\t]+(?:- )?id:[ \\t]*[\"']?" + Pattern.quote(id) + "[\"']?[ \\t]*$");
        for (var bucket : catalog.getChildren()) {
            for (var file : bucket.isDirectory() ? bucket.getChildren() : VirtualFile.EMPTY_ARRAY) {
                var element = ModelElements.of(file);
                if (element == null) continue;
                if (id.equals(element.id())) return element;
                try {
                    if (holder == null && inside.matcher(VfsUtil.loadText(file)).find()) holder = element;
                } catch (IOException e) {
                    LOG.warn("modux: could not read " + file.getPath(), e);
                }
            }
        }
        return holder;
    }

    private static @Nullable VirtualFile projectFile(VirtualFile catalog) {
        var projects = catalog.findChild(ModuxProject.PROJECTS_DIR);
        var files = projects == null ? VirtualFile.EMPTY_ARRAY : projects.getChildren();
        return files.length == 0 ? null : files[0];
    }

    private static @Nullable String text(JsonObject object, String field) {
        return object.has(field) && object.get(field).isJsonPrimitive() ? object.get(field).getAsString() : null;
    }

    /** One finding. {@code id} is what it is about; {@code element}, the element whose file has it. */
    record Found(ModelProblems provider, VirtualFile file, String text, String rule, boolean error,
                 @Nullable ModelElements.Element element, @Nullable String id) implements FileProblem, Navigatable {

        @Override
        public @NotNull ProblemsProvider getProvider() {
            return provider;
        }

        @Override
        public @NotNull VirtualFile getFile() {
            return file;
        }

        @Override
        public @NotNull String getText() {
            return text;
        }

        @Override
        public @NotNull String getDescription() {
            return text + " (" + rule + ")";
        }

        @Override
        public @NotNull String getGroup() {
            return "Modux";
        }

        @Override
        public @NotNull Icon getIcon() {
            return error ? AllIcons.General.Error : AllIcons.General.Warning;
        }

        @Override
        public void navigate(boolean requestFocus) {
            var shown = element == null ? ModelElements.of(file) : element; // what is derived when generating has no file
            if (shown != null) ElementSearch.show(provider.project, shown, element == null ? shown.id() : id, requestFocus);
        }

        @Override
        public boolean canNavigate() {
            return file.isValid();
        }

        @Override
        public boolean canNavigateToSource() {
            return canNavigate();
        }
    }
}
