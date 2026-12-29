package io.mateu.modux.plugin;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Runs the tests of the generated services and writes {@code docs/tests.md}, the same
 * as a page ({@code tests.html}) and a badge for a README ({@code tests-badge.svg}): what they answered,
 * which scenarios of the model hold, and how much code they went through. By default failures are reported only. Strict mode fails after writing the reports.
 */
@Mojo(name = "test-report", requiresProject = false)
public class TestReportMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    @Parameter(property = "modux.outputPath")
    private String outputPath;

    /** Require fresh, passing tests in every service and a passing test for every declared scenario. */
    @Parameter(property = "modux.test.strict", defaultValue = "false")
    private boolean strict;

    /** Only read what the last run left behind. */
    @Parameter(property = "modux.skipTests", defaultValue = "false")
    private boolean skipTests;

    static final String DEFAULT_COMMAND = "mvn -q clean test -Dmaven.test.failure.ignore=true";

    @Parameter(property = "modux.test.command", defaultValue = DEFAULT_COMMAND)
    private String testCommand;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var model = ModuxModel.read(ModuxModel.locate(modelPath));
            var output = Path.of(outputPath != null && !outputPath.isBlank()
                    ? outputPath : model.projectString("outputPath").orElse("generated")).toAbsolutePath().normalize();
            var report = run(model, output, skipTests, testCommand, getLog());
            if (strict) {
                var issues = report.strictIssues(output);
                if (!issues.isEmpty()) throw new IllegalStateException("Strict test report failed: " + String.join("; ", issues));
            }
        } catch (Exception e) {
            throw new MojoExecutionException("Test report failed: " + e.getMessage(), e);
        }
    }

    static TestReport run(ModuxModel model, Path output, boolean skipTests, String testCommand, Log log) throws Exception {
        if (Files.isDirectory(output)) {
            try (var dirs = Files.list(output)) {
                if (dirs.anyMatch(dir -> Files.isRegularFile(dir.resolve(".modux/portable.json")))) {
                    throw new IllegalStateException("test-report only supports Spring projects. Run the portable HTTP checks separately.");
                }
            }
        }
        var services = TestReport.services(output);
        if (services.isEmpty()) throw new IllegalStateException("No generated services at " + output + ": run modux:generate first");
        for (var service : skipTests ? java.util.List.<Path>of() : services) {
            log.info("Modux: testing " + service.getFileName() + "...");
            var exit = new ProcessBuilder(Arrays.asList(testCommand.trim().split("\\s+"))).directory(service.toFile())
                    .redirectInput(ProcessBuilder.Redirect.from(new java.io.File(
                            System.getProperty("os.name").startsWith("Windows") ? "NUL" : "/dev/null")))
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).start().waitFor();
            if (exit != 0) throw new IllegalStateException(service.getFileName() + " does not build; there is nothing to report");
        }
        var docs = Files.createDirectories(output.resolve("docs"));
        var report = TestReport.of(model, output);
        var markdown = report.markdown(docs);
        Files.writeString(docs.resolve("tests.md"), markdown);
        Files.writeString(docs.resolve("tests.html"), report.html());
        Files.writeString(docs.resolve("tests-badge.svg"), report.badge());
        markdown.lines().filter(l -> l.startsWith("- **")).forEach(l -> log.info("Modux: " + l.substring(2).replace("**", "")));
        log.info("Modux: " + docs.resolve("tests.md"));
        return report;
    }
}
