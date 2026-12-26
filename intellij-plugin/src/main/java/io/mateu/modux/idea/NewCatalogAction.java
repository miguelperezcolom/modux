package io.mateu.modux.idea;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.ui.Messages;
import com.google.gson.Gson;
import javax.lang.model.SourceVersion;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static io.mateu.modux.idea.ModuxActionSupport.tr;

/**
 * Initialise a modux catalog: create {@code .modux/} with its marker at the chosen directory
 * (§12.3). The catalog is the single, canonical home of the elements; views come next, as their
 * own documents.
 */
public final class NewCatalogAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        var project = event.getProject();
        var dir = ModuxActionSupport.targetDir(event);
        if (project == null || dir == null) return;

        var existing = ModuxProject.catalogIn(dir);
        if (existing != null || dir.findChild(ModuxProject.CATALOG_DIR) != null) {
            Messages.showInfoMessage(project, tr("A Modux model already exists in ", "Ya hay un modelo Modux en ")
                    + dir.getPath(), "Modux");
            return;
        }
        try {
            var slug = ModuxActionSupport.slug(dir.getName());
            WriteCommandAction.writeCommandAction(project).withName("Init Modux Catalog").<IOException>run(() -> {
                var root = dir.createChildDirectory(this, ModuxProject.CATALOG_DIR);
                var file = root.createChildDirectory(this, "projects").createChildData(this, slug + ".yaml");
                file.setBinaryContent(projectYaml(slug, dir.getName()).getBytes(StandardCharsets.UTF_8));
            });
            if (Messages.showYesNoDialog(project,
                    tr("Model created. Open a blank view to start drawing?", "Modelo creado. ¿Abrir una vista para empezar a dibujar?"),
                    "Modux", tr("Open first view", "Abrir primera vista"), tr("Later", "Más tarde"),
                    Messages.getQuestionIcon()) == Messages.YES) {
                NewViewAction.create(project, dir, slug);
            }
        } catch (IOException e) {
            Messages.showErrorDialog(project, tr("Could not create the model. ", "No se pudo crear el modelo. ")
                    + e.getMessage(), "Modux");
        }
    }

    /** The seeded project element: identity and where generation goes, all of it editable. */
    static String projectYaml(String slug, String name) {
        var part = slug.replace("-", "");
        if (!SourceVersion.isIdentifier(part) || SourceVersion.isKeyword(part)) part = "app" + part;
        var pkg = "com.example." + part;
        return "id: " + slug + "\n"
                + "name: " + new Gson().toJson(name) + "\n"
                + "packageName: " + pkg + "\n"
                + "outputPath: generated\n";
    }
}
