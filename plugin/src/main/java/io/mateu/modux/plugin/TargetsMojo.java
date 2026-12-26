package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Inspect service targets without generating code. Use validate to enforce support. */
@Mojo(name = "targets", requiresProject = false)
public class TargetsMojo extends AbstractMojo {
    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    String modelPath;

    @Parameter(property = "modux.projectId")
    String projectId;

    /** Optional JSON file for comparing runtime and module assignments across versions. */
    @Parameter(property = "modux.targets.report")
    String report;

    @Override
    public void execute() throws MojoExecutionException {
        var previous = System.getProperty("modux.model-file");
        try {
            var path = ModuxModel.locate(modelPath);
            var model = ModuxModel.read(path);
            var id = projectId != null && !projectId.isBlank() ? projectId : model.projectString("id")
                    .orElseThrow(() -> new IllegalStateException("The project has no id"));
            System.setProperty("modux.model-file", path.toAbsolutePath().toString());
            try (var ctx = ModuxContext.create()) {
                var targets = ctx.getBean(GenerateCodeUseCase.class).targetPlan(id);
                getLog().info("Modux: " + id + " has " + targets.size() + " service target(s)");
                for (var target : targets) {
                    getLog().info(target.serviceId() + " -> " + target.profile() + (target.defaulted() ? " (default)" : "")
                            + " " + target.status() + " modules=" + target.moduleIds());
                }
                if (report != null && !report.isBlank()) {
                    var file = Path.of(report).toAbsolutePath();
                    Files.createDirectories(file.getParent());
                    new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(file.toFile(),
                            Map.of("projectId", id, "targets", targets));
                }
            }
        } catch (Exception e) {
            throw new MojoExecutionException("Could not inspect service targets: " + e.getMessage(), e);
        } finally {
            if (previous == null) System.clearProperty("modux.model-file");
            else System.setProperty("modux.model-file", previous);
        }
    }
}
