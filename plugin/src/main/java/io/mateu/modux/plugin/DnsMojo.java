package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Path;

/**
 * Compares the records the model's domains declare with what their DNS providers have, and shows the
 * difference. It changes nothing without {@code -Dmodux.apply}, and never a record modux did not
 * create. Run it after {@code modux:generate}.
 */
@Mojo(name = "dns")
public class DnsMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    @Parameter(property = "modux.outputPath")
    private String outputPath;

    /** Do it, not only show it. */
    @Parameter(property = "modux.apply", defaultValue = "false")
    private boolean apply;

    /** Remove too the records modux created and nothing declares any more. */
    @Parameter(property = "modux.prune", defaultValue = "false")
    private boolean prune;

    @Override
    public void execute() throws MojoExecutionException {
        boolean done;
        try {
            var model = ModuxModel.read(ModuxModel.locate(modelPath));
            var output = outputPath != null && !outputPath.isBlank()
                    ? outputPath : model.projectString("outputPath").orElse("generated");
            var targets = new ObjectMapper().readTree(Path.of(output).toAbsolutePath().resolve("deploy/targets.json").toFile());
            done = new Dns(getLog()::info, name -> DnsProviders.forName(name, System::getenv)).run(targets, apply, prune);
        } catch (Exception e) {
            throw new MojoExecutionException("DNS failed: " + e.getMessage(), e);
        }
        if (!done && apply) {
            throw new MojoExecutionException("DNS: there are conflicts with records modux did not create; see above");
        }
    }
}
