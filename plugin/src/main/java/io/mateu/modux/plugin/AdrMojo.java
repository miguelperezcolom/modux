package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateadr.GenerateAdrsUseCase;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Path;

/** Writes the architecture decisions of the model as ADR files, one each, with an index. */
@Mojo(name = "adr", threadSafe = true)
public class AdrMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    @Parameter(property = "modux.adr.output", defaultValue = "${project.basedir}/docs/adr")
    private String output;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            System.setProperty("modux.model-file", ModuxModel.locate(modelPath).toAbsolutePath().toString());
            try (var ctx = ModuxContext.create()) {
                var written = ctx.getBean(GenerateAdrsUseCase.class).writeTo(Path.of(output));
                getLog().info(written.isEmpty() ? "Modux: the model has no decisions (decisions)."
                        : "Modux: " + (written.size() - 1) + " decision(s) written to " + output);
            }
        } catch (Exception e) {
            throw new MojoExecutionException("Writing the decisions failed: " + e.getMessage(), e);
        }
    }
}
