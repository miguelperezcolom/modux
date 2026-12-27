package io.mateu.modux.idea;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

import static io.mateu.modux.idea.ModuxActionSupport.tr;

/** Create a view relative to the selected folder and open it in the graphical editor. */
public final class NewViewAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        var project = event.getProject();
        var dir = ModuxActionSupport.targetDir(event);
        if (project == null || dir == null) return;

        var name = Messages.showInputDialog(project, tr(
                "View name or relative path (e.g. views/sales/orders/01-af/Overview)",
                "Nombre o ruta relativa (p. ej. views/sales/orders/01-af/Resumen)"), tr("New Modux View", "Nueva vista Modux"), null);
        if (name == null || name.isBlank()) return;
        create(project, dir, name);
    }

    static void create(Project project, VirtualFile dir, String name) {
        if (ModuxProject.catalogRootFor(dir) == null) {
            Messages.showWarningDialog(project, tr(
                    "Create a Modux Model before opening this view.",
                    "Crea un modelo Modux antes de abrir esta vista."), "Modux");
        }
        try {
            var view = WriteCommandAction.writeCommandAction(project)
                    .withName("New Modux View")
                    .<VirtualFile, IOException>compute(() -> ViewFiles.create(dir, name, null, List.of(), false));
            FileEditorManager.getInstance(project).openFile(view, true);
        } catch (IOException e) {
            Messages.showErrorDialog(project, tr("Could not create the view. ", "No se pudo crear la vista. ") + e.getMessage(), "Modux");
        }
    }
}
