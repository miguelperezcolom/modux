package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.importarchimate.ImportArchimateCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.importarchimate.ImportArchimateUseCase;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Bootstraps the model from an ArchiMate model (Archi's .archimate, or the Open Group exchange
 * format): application components become bounded contexts (or external systems, when marked
 * {@code modux=external}), the events they trigger domain events, the rest ArchiMate elements and
 * relations. Re-import updates in place.
 */
@Mojo(name = "import-archimate")
public class ImportArchimateMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    @Parameter(property = "modux.filePath", required = true)
    private String filePath;

    @Override
    public void execute() throws MojoExecutionException {
        getLog().info("Modux import-archimate: " + filePath);
        var model = ModuxModel.modelFile(modelPath, null);
        getLog().info("Modux import-archimate: into " + model);
        System.setProperty("modux.model-file", model.toString());
        try (var ctx = ModuxContext.create()) {
            var result = ctx.getBean(ImportArchimateUseCase.class).handle(new ImportArchimateCommand(filePath));
            getLog().info("Modux import-archimate: " + result.boundedContexts() + " bounded contexts, "
                    + result.externalSystems() + " external systems, " + result.domainEvents() + " domain events, "
                    + result.elements() + " other elements, " + result.relations() + " relations");
        } catch (Exception e) {
            throw new MojoExecutionException("ArchiMate import failed: " + e.getMessage(), e);
        }
    }
}
