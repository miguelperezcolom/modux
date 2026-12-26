package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.GenerateFunctionalAnalysesUseCase;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Path;

/** Writes the document of each functional analysis of the model, with what resolves each requirement. */
@Mojo(name = "af", threadSafe = true)
public class AfMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    @Parameter(property = "modux.af.output", defaultValue = "${project.basedir}/docs/af")
    private String output;

    /** The generated system, whose last test run says what is proven. It may not exist yet. */
    @Parameter(property = "modux.outputPath")
    private String outputPath;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var model = ModuxModel.read(ModuxModel.locate(modelPath));
            var generated = Path.of(outputPath != null && !outputPath.isBlank()
                    ? outputPath : model.projectString("outputPath").orElse("generated")).toAbsolutePath().normalize();
            var outcomes = TestReport.outcomes(model, generated);
            System.setProperty("modux.model-file", ModuxModel.locate(modelPath).toAbsolutePath().toString());
            try (var ctx = ModuxContext.create()) {
                var written = ctx.getBean(GenerateFunctionalAnalysesUseCase.class).writeTo(Path.of(output), outcomes);
                if (written.isEmpty()) getLog().info("Modux: the model has no functional analysis (functionalAnalyses).");
                written.forEach(file -> getLog().info("Modux: functional analysis written to " + file));
            }
        } catch (Exception e) {
            throw new MojoExecutionException("Writing the functional analyses failed: " + e.getMessage(), e);
        }
    }
}
