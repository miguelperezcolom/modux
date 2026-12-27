package io.mateu.modux.idea;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.ui.Messages;
import com.google.gson.Gson;
import com.intellij.ide.plugins.PluginManagerCore;
import com.intellij.openapi.extensions.PluginId;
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
            var open = tr("Open first view", "Abrir primera vista");
            var later = tr("Later", "Más tarde");
            var hasPom = dir.findChild("pom.xml") != null;
            var options = hasPom ? new String[]{open, later}
                    : new String[]{open, tr("Add pom.xml and open", "Añadir pom.xml y abrir"), later};
            int choice = Messages.showDialog(project, hasPom
                            ? tr("Model created. Open a blank view?", "Modelo creado. ¿Abrir una vista en blanco?")
                            : tr("Model created. Add a Maven project now to enable Check and Run, or open just the view.",
                                 "Modelo creado. Puedes añadir el proyecto Maven para comprobar y ejecutar o abrir solo la vista."),
                    "Modux", options, 0, Messages.getQuestionIcon());
            if (!hasPom && choice == 1) {
                var descriptor = PluginManagerCore.getPlugin(PluginId.getId("io.mateu.modux"));
                if (descriptor == null) throw new IOException("Missing Modux plugin descriptor");
                var pom = starterPom(slug, generatorVersion(descriptor.getVersion()));
                WriteCommandAction.writeCommandAction(project).withName("Add Modux Maven project").<IOException>run(() -> {
                    if (dir.findChild("pom.xml") == null)
                        dir.createChildData(this, "pom.xml").setBinaryContent(pom.getBytes(StandardCharsets.UTF_8));
                });
            }
            if (choice == 0 || !hasPom && choice == 1) NewViewAction.create(project, dir, slug);
        } catch (IOException e) {
            Messages.showErrorDialog(project, tr("Could not create the model. ", "No se pudo crear el modelo. ")
                    + e.getMessage(), "Modux");
        }
    }

    /** IDE-specific builds share the three-component Maven release. */
    static String generatorVersion(String version) {
        return version.replaceFirst("^([0-9]+[.][0-9]+[.][0-9]+)[.][0-9]+$", "$1");
    }

    static String starterPom(String slug, String version) {
        if (!slug.matches("[a-z0-9-]+") || !version.matches("[a-zA-Z0-9._-]+"))
            throw new IllegalArgumentException("Invalid Maven coordinates");
        return """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>com.example</groupId>
                  <artifactId>%s</artifactId>
                  <version>1.0-SNAPSHOT</version>
                  <packaging>pom</packaging>
                  <build>
                    <plugins>
                      <plugin>
                        <groupId>io.mateu.modux</groupId>
                        <artifactId>modux-maven-plugin</artifactId>
                        <version>%s</version>
                      </plugin>
                    </plugins>
                  </build>
                </project>
                """.formatted(slug, version);
    }

    /** The seeded project element: identity and where generation goes, all of it editable. */
    static String projectYaml(String slug, String name) {
        var part = slug.replace("-", "");
        if (!SourceVersion.isIdentifier(part) || SourceVersion.isKeyword(part)) part = "app" + part;
        var pkg = "com.example." + part;
        return "id: " + new Gson().toJson(slug) + "\n"
                + "name: " + new Gson().toJson(name) + "\n"
                + "packageName: " + pkg + "\n"
                + "outputPath: generated\n";
    }
}
