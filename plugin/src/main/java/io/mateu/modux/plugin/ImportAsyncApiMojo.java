package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.importasyncapi.ImportAsyncApiCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.importasyncapi.ImportAsyncApiUseCase;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Imports an AsyncAPI (2.x or 3.x) contract into a bounded context: what the application sends becomes
 * a domain event on the channel's topic, what it receives a subscription, the message payloads models.
 */
@Mojo(name = "import-asyncapi")
public class ImportAsyncApiMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    /** Deprecated: the model a build reads is {@code modelPath}, as for the other goals. Still honoured when set. */
    @Parameter(property = "modux.specFile")
    private String specFile;

    /**
     * The bounded context that owns the imported events and subscriptions. Optional when the model
     * has exactly one; required (the goal fails, naming them) when it has several.
     */
    @Parameter(property = "modux.boundedContextId")
    private String boundedContextId;

    @Parameter(property = "modux.filePath", required = true)
    private String filePath;

    /**
     * The contract is the producer's (a provider's, as published): what it sends becomes a
     * subscription of this context. By default the contract describes this context itself.
     */
    @Parameter(property = "modux.asConsumer", defaultValue = "false")
    private boolean asConsumer;

    @Override
    public void execute() throws MojoExecutionException {
        getLog().info("Modux import-asyncapi: " + filePath);
        if (specFile != null && !specFile.isBlank()) {
            getLog().warn("Modux: modux.specFile is deprecated; use modux.modelPath (default: the project's modux/ or .modux/)");
        }
        var model = ModuxModel.modelFile(modelPath, specFile);
        getLog().info("Modux import-asyncapi: into " + model);
        System.setProperty("modux.model-file", model.toString());

        try (var ctx = ModuxContext.create()) {
            ctx.getBean(ImportAsyncApiUseCase.class)
               .handle(new ImportAsyncApiCommand(boundedContextId, filePath, asConsumer));
        } catch (Exception e) {
            throw new MojoExecutionException("AsyncAPI import failed: " + e.getMessage(), e);
        }
    }
}
