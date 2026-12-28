package io.mateu.modux.plugin;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What changed in the generated system since its last release, what it breaks and for whom, in
 * {@code docs/changes.md}. Fails while a change that breaks something is not accepted in a record of
 * {@code changes/}, next to the model.
 */
@Mojo(name = "changes", requiresProject = false)
public class ChangesMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    String modelPath;

    @Parameter(property = "modux.outputPath")
    String outputPath;

    /** Starts {@code changes/<name>.yaml} with what is not accepted yet. */
    @Parameter(property = "modux.changes.record")
    String record;

    /** Closes a version: the next changes are compared with what there is now. */
    @Parameter(property = "modux.changes.release")
    String release;

    /** Bind accepted changes to the service versions and environments in a CI JSON file at release. */
    @Parameter(property = "modux.changes.bindings")
    String bindings;

    /** Require a rollout plan and verification evidence for changes that need approval. */
    @Parameter(property = "modux.changes.strict", defaultValue = "false")
    boolean strict;

    /** False: only tell. */
    @Parameter(property = "modux.changes.fail", defaultValue = "true")
    private boolean fail;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var located = ModuxModel.locate(modelPath).toAbsolutePath().normalize();
            var model = ModuxModel.read(located);
            var output = Path.of(outputPath != null && !outputPath.isBlank()
                    ? outputPath : model.projectString("outputPath").orElse("generated")).toAbsolutePath().normalize();
            var changes = Changes.of(Files.isDirectory(located) ? located : located.getParent(), output, bindings != null);
            var closing = release != null && !release.isBlank();
            if (bindings != null && (!closing || bindings.isBlank() || (record != null && !record.isBlank())))
                throw new IllegalArgumentException("Use modux.changes.bindings with a release and without record");
            var evidence = bindings == null ? null : changes.bind(Path.of(bindings), model, release);
            var report = output.resolve("docs/changes.md");
            Files.writeString(report, changes.markdown(null));
            Files.writeString(output.resolve("docs/changes.json"), changes.json());   // what the editor shows
            if (changes.baseline() == null) getLog().info("Modux: nothing released yet; -Dmodux.changes.release=<version> closes the first one");
            for (var item : changes.items()) {
                var line = "Modux: " + item.change().level() + " " + item.key()
                        + (item.affects().isEmpty() ? "" : " — affects " + String.join(", ", item.affects()));
                if (item.pending()) getLog().warn(line);
                else getLog().info(line + (item.acceptedIn() == null ? "" : " — accepted in " + item.acceptedIn()));
            }
            getLog().info("Modux: " + report);
            var pending = changes.pending().size();
            if (record != null && !record.isBlank()) {
                if (pending == 0) getLog().info("Modux: nothing to accept, no record started");
                else getLog().info("Modux: " + changes.record(record) + ": say why, and who approved it");
                return;
            }
            if (pending > 0 && (fail || closing)) {
                throw new IllegalStateException(pending + " change" + (pending == 1 ? "" : "s") + " that nobody accepted. Undo, or run"
                        + " modux:changes -Dmodux.changes.record=<name> and fill in why and approvedBy");
            }
            if (strict) {
                var issues = changes.rolloutIssues();
                if (!issues.isEmpty()) {
                    var message = "Incomplete rollout records: " + String.join("; ", issues);
                    if (fail || closing) throw new IllegalStateException(message);
                    getLog().warn("Modux: " + message);
                }
            }
            if (closing) getLog().info("Modux: released " + release + ": " + changes.release(release, evidence));
            // compared with what was just released, nothing has changed
            if (closing)
                Files.writeString(output.resolve("docs/changes.json"), Changes.of(Files.isDirectory(located) ? located : located.getParent(), output).json());
        } catch (Exception e) {
            throw new MojoExecutionException("Changes: " + e.getMessage(), e);
        }
    }
}
