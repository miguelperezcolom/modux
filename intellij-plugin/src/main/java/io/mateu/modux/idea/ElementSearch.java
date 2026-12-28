package io.mateu.modux.idea;

import com.intellij.icons.AllIcons;
import com.intellij.navigation.ChooseByNameContributorEx;
import com.intellij.navigation.ItemPresentation;
import com.intellij.navigation.NavigationItem;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.psi.search.FilenameIndex;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.Processor;
import com.intellij.util.indexing.FindSymbolParameters;
import com.intellij.util.indexing.IdFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.util.List;

/**
 * Search Everywhere (double Shift) finds the elements of the model by their name, and opens each
 * one in the graphical editor: selected, in a view that shows it.
 */
public final class ElementSearch implements ChooseByNameContributorEx {

    @Override
    public void processNames(@NotNull Processor<? super String> processor, @NotNull GlobalSearchScope scope, @Nullable IdFilter filter) {
        for (var element : elements(scope)) if (!processor.process(element.name())) return;
    }

    @Override
    public void processElementsWithName(@NotNull String name, @NotNull Processor<? super NavigationItem> processor, @NotNull FindSymbolParameters parameters) {
        for (var element : elements(parameters.getSearchScope()))
            if (name.equals(element.name()) && !processor.process(new Item(parameters.getProject(), element))) return;
    }

    private static List<ModelElements.Element> elements(GlobalSearchScope scope) {
        var project = scope.getProject();
        if (project == null) return List.of();
        return FilenameIndex.getAllFilesByExt(project, "yaml", scope).stream()
                .map(ModelElements::of).filter(java.util.Objects::nonNull).toList();
    }

    private record Item(Project project, ModelElements.Element element) implements NavigationItem {

        @Override
        public String getName() {
            return element.name();
        }

        @Override
        public ItemPresentation getPresentation() {
            return new ItemPresentation() {
                @Override
                public String getPresentableText() {
                    return element.name();
                }

                @Override
                public String getLocationString() {
                    return ModelElements.kind(element.type());
                }

                @Override
                public Icon getIcon(boolean unused) {
                    return AllIcons.FileTypes.Diagram;
                }
            };
        }

        @Override
        public boolean canNavigate() {
            return element.file().isValid();
        }

        @Override
        public boolean canNavigateToSource() {
            return canNavigate();
        }

        @Override
        public void navigate(boolean requestFocus) {
            show(project, element, requestFocus);
        }
    }

    /** Opens the view and selects the element; without a view, or without a browser for it, its YAML. */
    static void show(Project project, ModelElements.Element element, boolean focus) {
        show(project, element, element.id(), focus);
    }

    /** The same, for something inside the element: {@code id} is what is selected. */
    static void show(Project project, ModelElements.Element element, String id, boolean focus) {
        var manager = FileEditorManager.getInstance(project);
        var view = ModelElements.viewOf(element, List.of(manager.getSelectedFiles().length > 0 ? manager.getSelectedFiles() : manager.getOpenFiles()));
        var target = view == null ? element.file() : view;
        for (var editor : manager.openFile(target, focus)) {
            if (!(editor instanceof ModuxFileEditor modux)) continue;
            manager.setSelectedEditor(target, ModuxFileEditorProvider.TYPE);
            modux.show(id);
            return;
        }
        if (view != null) manager.openFile(element.file(), focus);
    }
}
