package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.GenerateHlaUseCase;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Path;

/**
 * Writes the architecture document of the whole system in the chapters of arc42: {@code template.md},
 * once and for people to write in, and {@code architecture.md}, every time.
 */
@Mojo(name = "arc42", threadSafe = true)
public class Arc42Mojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    /** The folder of the template and the document. */
    @Parameter(property = "modux.arc42.output", defaultValue = "${project.basedir}/docs/arc42")
    private String output;

    /** The generated system, whose last test run says which requirements are proven, and whose containers and environments are drawn. It may not exist yet. */
    @Parameter(property = "modux.outputPath")
    private String outputPath;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var model = ModuxModel.read(ModuxModel.locate(modelPath));
            var outcomes = TestReport.outcomes(model, outputPath);
            System.setProperty("modux.model-file", ModuxModel.locate(modelPath).toAbsolutePath().toString());
            try (var ctx = ModuxContext.create()) {
                ctx.getBean(GenerateHlaUseCase.class).writeArc42(Path.of(output), outcomes, TestReport.outputOf(model, outputPath))
                        .forEach(file -> getLog().info("Modux: architecture document written to " + file));
            }
        } catch (Exception e) {
            throw new MojoExecutionException("The architecture document could not be written: " + e.getMessage(), e);
        }
    }
}
