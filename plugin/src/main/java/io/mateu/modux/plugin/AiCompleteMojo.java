package io.mateu.modux.plugin;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Implements the pending hooks of the custom zone with the developer's local AI command line, from
 * the intent the model wrote on them. Run it after {@code modux:generate}. It needs no API key, and
 * leaves alone every hook that is already implemented.
 */
@Mojo(name = "ai-complete")
public class AiCompleteMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    @Parameter(property = "modux.outputPath")
    private String outputPath;

    /** Reads the prompt on stdin and answers on stdout. */
    @Parameter(property = "modux.ai.command", defaultValue = "claude -p --output-format text")
    private String aiCommand;

    @Parameter(property = "modux.ai.build", defaultValue = "mvn -q compile -DskipTests")
    private String buildCommand;

    /** How the tests written from the scenarios are compiled. */
    @Parameter(property = "modux.ai.testBuild", defaultValue = "mvn -q test-compile")
    private String testBuildCommand;

    /** How they are run, to say which hold; {@code -Dtest=} is added to it. */
    @Parameter(property = "modux.ai.test", defaultValue = "mvn -q test -Dsurefire.failIfNoSpecifiedTests=false")
    private String testCommand;

    /** Check portable proposal provenance without invoking the AI or writing any code. */
    @Parameter(property = "modux.ai.checkProposals", defaultValue = "false")
    private boolean checkProposals;

    @Parameter(property = "modux.ai.timeoutMinutes", defaultValue = "15")
    private long timeoutMinutes;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var model = ModuxModel.read(ModuxModel.locate(modelPath));
            var output = outputPath != null && !outputPath.isBlank()
                    ? outputPath : model.projectString("outputPath").orElse("generated");
            var implementer = new HookImplementer(
                    new HookImplementer.Settings(words(aiCommand), words(buildCommand), timeoutMinutes,
                            words(testBuildCommand), words(testCommand)),
                    getLog()::info);
            if (checkProposals) {
                implementer.checkProposals(Path.of(output).toAbsolutePath());
                getLog().info("Modux: no stale proposals for the active portable profiles.");
                return;
            }
            var written = implementer.implementAll(Path.of(output).toAbsolutePath());
            getLog().info("Modux: " + written.size() + " custom file(s) or review proposals written. Review them before committing.");
        } catch (Exception e) {
            throw new MojoExecutionException("AI completion failed: " + e.getMessage(), e);
        }
    }

    private static List<String> words(String command) {
        return Arrays.asList(command.trim().split("\\s+"));
    }
}
