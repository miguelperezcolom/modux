package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.GenerateHlaUseCase;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Path;

/** Writes the project's high-level architecture document, derived from its model. */
@Mojo(name = "hla", threadSafe = true)
public class HlaMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    @Parameter(property = "modux.hla.output", defaultValue = "${project.basedir}/HLA.generated.md")
    private String output;

    /** The folder with a document per HLA of the model ({@code hlas}). */
    @Parameter(property = "modux.hlas.output", defaultValue = "${project.basedir}/docs/hla")
    private String eachOutput;

    /** The generated system, whose last test run says which requirements are proven. It may not exist yet. */
    @Parameter(property = "modux.outputPath")
    private String outputPath;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var outcomes = TestReport.outcomes(ModuxModel.read(ModuxModel.locate(modelPath)), outputPath);
            System.setProperty("modux.model-file", ModuxModel.locate(modelPath).toAbsolutePath().toString());
            try (var ctx = ModuxContext.create()) {
                var written = ctx.getBean(GenerateHlaUseCase.class).writeTo(Path.of(output));
                getLog().info("Modux: HLA written to " + written);
                ctx.getBean(GenerateHlaUseCase.class).writeEach(Path.of(eachOutput), outcomes)
                        .forEach(file -> getLog().info("Modux: HLA written to " + file));
            }
        } catch (Exception e) {
            throw new MojoExecutionException("HLA generation failed: " + e.getMessage(), e);
        }
    }
}
