package io.mateu.modux.plugin;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Files;
import java.nio.file.Path;

/** Compare the service versions observed by delivery tooling with their desired versions. */
@Mojo(name = "deployments", requiresProject = false)
public class DeploymentsMojo extends AbstractMojo {
    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    String modelPath;

    @Parameter(property = "modux.outputPath")
    String outputPath;

    @Parameter(property = "modux.deployments.snapshot")
    String snapshot;

    @Parameter(property = "modux.deployments.check", defaultValue = "false")
    boolean check;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var path = ModuxModel.locate(modelPath).toAbsolutePath().normalize();
            var model = ModuxModel.read(path);
            var projectOutput = model.projectString("outputPath").orElse("generated");
            var directory = Files.isDirectory(path) ? path : path.getParent();
            var input = directory.resolve("changes/deployments.json");
            if (snapshot != null && !snapshot.isBlank()) input = Path.of(snapshot);
            else if (Files.notExists(input)) input = null;
            var report = Deployments.read(model, input);
            var docs = Path.of(outputPath == null || outputPath.isBlank() ? projectOutput : outputPath).resolve("docs");
            Files.createDirectories(docs);
            var json = docs.resolve("deployments.json");
            var markdown = docs.resolve("deployments.md");
            if (input != null && (Files.exists(json) && Files.isSameFile(input, json) || Files.exists(markdown) && Files.isSameFile(input, markdown)))
                throw new IllegalArgumentException("Snapshot must be separate from the deployment reports");
            Files.writeString(json, report.json());
            Files.writeString(markdown, report.markdown());
            getLog().info("Modux: " + markdown);
            if (check) report.check();
        } catch (Exception e) {
            throw new MojoExecutionException("Deployments: " + e.getMessage(), e);
        }
    }
}
