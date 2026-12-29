package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ServiceTarget;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateadr.GenerateAdrsUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.GenerateFunctionalAnalysesUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.GenerateHlaUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelJsonSchemaGenerator;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Refresh the derived artifacts in a trusted project. COORDINATED and CRITICAL run fresh
 * Spring tests or portable HTTP scenarios. A passing run covers automated gates only, never approval,
 * release or deployment. Run outside a parallel reactor, like the underlying generation goals.
 */
@Mojo(name = "evolve")
public class EvolveMojo extends AbstractMojo {
    enum Level { LOCAL, COORDINATED, CRITICAL }

    @Parameter(defaultValue = "${project.basedir}", readonly = true, required = true)
    File basedir;

    @Parameter(property = "modux.evolve.level", defaultValue = "CRITICAL")
    String level = "CRITICAL";

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    String modelPath;

    @Parameter(property = "modux.outputPath")
    String outputPath;

    @Parameter(property = "modux.packageName")
    String packageName;

    @Parameter(property = "modux.ignoredReferences")
    List<String> ignoredReferences = new ArrayList<>();

    @Parameter(defaultValue = "${session.offline}", readonly = true)
    boolean offline;

    @Parameter(property = "modux.grpc.baseline")
    File grpcBaseline;

    @Override
    public void execute() throws MojoFailureException {
        var previous = System.getProperty("modux.model-file");
        try {
            var root = basedir.toPath().toRealPath();
            var target = Files.createDirectories(inside(root, "target"));
            try (var channel = FileChannel.open(target.resolve("modux-evolve.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                 var lock = channel.tryLock()) {
                if (lock == null) throw new MojoFailureException("Evolution already running in this module");
                var report = new EvolutionReport(target.resolve("modux-evolve.json"), level);
                boolean completed = false;
                EvolutionReport.Status status;
                try {
                    refresh(root, target, report);
                    completed = true;
                } finally {
                    status = report.finish(completed);
                    getLog().info("Modux evolution " + status + " — " + target.resolve("modux-evolve.json"));
                }
                if (status != EvolutionReport.Status.PASSED) {
                    throw new MojoFailureException("Evolution " + status + ". See target/modux-evolve.json");
                }
            }
        } catch (MojoFailureException e) {
            throw e;
        } catch (Exception e) {
            throw new MojoFailureException("Evolution failed: " + e.getMessage(), e);
        } finally {
            if (previous == null) System.clearProperty("modux.model-file");
            else System.setProperty("modux.model-file", previous);
        }
    }

    private void refresh(Path root, Path target, EvolutionReport report) throws Exception {
        var risk = Level.valueOf(level);
        var path = ModuxModel.locate(inside(root, modelPath).toString());
        rejectLinks(path, false);
        var schema = (Files.isDirectory(path) ? path : path.getParent()).resolve(SchemaMojo.SCHEMA_FILE);
        if (schema.equals(path) || Files.isSymbolicLink(schema)) throw new IOException("Invalid schema destination");
        var snapshot = ModuxModel.readAll(path).data();
        var model = ModuxModel.read(path);
        var project = (ProjectEntity) model.project();
        var output = inside(root, outputPath == null || outputPath.isBlank()
                ? model.projectString("outputPath").orElse("generated") : outputPath);
        var docs = inside(root, "docs");
        if (path.startsWith(output) || output.startsWith(path) || docs.startsWith(output)
                || output.startsWith(docs) || target.equals(output) || path.startsWith(docs))
            throw new IllegalArgumentException("Use separate model, documentation and generation directories");
        rejectLinks(output, true);
        for (String folder : List.of("af", "hla", "adr", "arc42")) {
            rejectLinks(docs.resolve(folder), false);
        }
        inside(root, "HLA.generated.md");
        report.pass("Single project and separate output directories");

        report.start("validate");
        var findings = inside(root, "target/modux-evolve-findings.json");
        ValidateMojo.validate(path, output, findings, ignoredReferences, getLog());
        report.pass("Model and custom steps checked. See target/modux-evolve-findings.json");

        System.setProperty("modux.model-file", path.toString());
        try (var context = ModuxContext.create()) {
            report.start("generate");
            var generator = context.getBean(GenerateCodeUseCase.class);
            var services = generator.effectiveServices(project);
            var portable = services.stream().anyMatch(s -> ServiceTarget.of(s).status() == ServiceTarget.Status.EXPERIMENTAL);
            var pkg = packageName == null || packageName.isBlank() ? project.packageName() : packageName;
            if (pkg == null || pkg.isBlank()) throw new IllegalArgumentException("Missing packageName");
            generator.handle(new GenerateCodeCommand(project.id(), output.toString(), pkg, false));
            report.pass(services.size() + " service(s). See .modux/generated-manifest.json in the output");

            report.start("schema");
            var json = new ObjectMapper().writerWithDefaultPrettyPrinter()
                    .writeValueAsString(new ModelJsonSchemaGenerator().fullSchema());
            if (!Files.exists(schema) || !Files.readString(schema).equals(json)) Files.writeString(schema, json);
            report.pass(SchemaMojo.SCHEMA_FILE);

            proposals(report, output, portable);
            compatibility(report, risk, path, output);
            Map<String, ScenarioOutcome> outcomes;
            try {
                outcomes = tests(report, risk, model, output, services);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw interrupted;
            } catch (Exception failure) {
                getLog().error("Cannot complete generated tests", failure);
                report.fail("Could not run or read all generated tests. See Maven output.");
                outcomes = Map.of();
            }

            report.start("af");
            var analyses = context.getBean(GenerateFunctionalAnalysesUseCase.class)
                    .writeTo(docs.resolve("af"), outcomes);
            report.pass("Functional analyses: " + analyses.size());
            report.start("hla");
            var hla = context.getBean(GenerateHlaUseCase.class);
            hla.writeTo(root.resolve("HLA.generated.md"));
            var designs = hla.writeEach(docs.resolve("hla"), outcomes);
            report.pass("System HLA and " + designs.size() + " design artifacts");
            report.start("adr");
            var decisions = context.getBean(GenerateAdrsUseCase.class).writeTo(docs.resolve("adr"));
            report.pass(decisions.size() + " decision artifacts");
            report.start("arc42");
            hla.writeArc42(docs.resolve("arc42"), outcomes);
            report.pass("Architecture rendered from the current template");
        }
        report.start("consistency");
        if (!snapshot.equals(ModuxModel.readAll(path).data())) {
            throw new IllegalStateException("Model changed during evolution. Run again.");
        }
        report.pass("Model unchanged during the run");
    }

    void proposals(EvolutionReport report, Path output, boolean portable) throws Exception {
        report.start("proposals");
        if (!portable) {
            report.skip("No portable service");
            return;
        }
        // No AI or build commands are configured for this read-only check.
        var checker = new HookImplementer(new HookImplementer.Settings(List.of(), List.of(), 1), getLog()::info);
        try {
            checker.checkProposals(output);
        } catch (IOException failure) {
            getLog().error(failure.getMessage());
            report.fail("Review portable proposal provenance. See Maven output.");
            return;
        }
        report.pass("No stale proposals in active portable profiles");
    }

    void compatibility(EvolutionReport report, Level risk, Path path, Path output) throws Exception {
        report.start("changes");
        var docs = output.resolve("docs");
        if (Files.isRegularFile(docs.resolve("catalog.json"))) {
            var changes = Changes.of(Files.isDirectory(path) ? path : path.getParent(), output);
            Files.writeString(docs.resolve("changes.md"), changes.markdown(null));
            Files.writeString(docs.resolve("changes.json"), changes.json());
            if (risk == Level.LOCAL) {
                report.skip("Change log refreshed. No release gate at LOCAL.");
            } else if (changes.baseline() == null) {
                report.block("A released catalog baseline is required");
            } else if (!changes.comparable()) {
                report.block("A compatible catalog for this project is required");
            } else if (!changes.pending().isEmpty()) {
                report.block(changes.pending().size() + " unaccepted changes. Review docs/changes.md in the output");
            } else if (risk == Level.CRITICAL && !changes.rolloutIssues().isEmpty()) {
                report.block("Incomplete rollout records. Review docs/changes.md in the output");
            } else report.pass(changes.items().size() + " changes reviewed against the catalog baseline");
        } else if (risk == Level.LOCAL) report.skip("No generated catalog");
        else report.block("No generated catalog available for comparison");

        report.start("grpc");
        var current = docs.resolve("grpc");
        if (risk == Level.LOCAL) report.skip("Not required at LOCAL");
        else if (grpcBaseline != null) {
            var issues = GrpcCompatibility.compare(grpcBaseline.toPath(), current);
            if (issues.isEmpty()) report.pass("Append-only gRPC contracts");
            else {
                issues.forEach(issue -> getLog().error(issue));
                report.fail(issues.size() + " incompatible gRPC changes");
            }
        } else if (hasProtos(current)) report.block("Provide -Dmodux.grpc.baseline with released gRPC contracts");
        else report.skip("No current gRPC contracts or supplied baseline");
    }

    private Map<String, ScenarioOutcome> tests(EvolutionReport report, Level risk, ModuxModel model, Path output,
                                               List<ServiceEntity> services) throws Exception {
        report.start("tests");
        var expected = services.stream().map(GenerateCodeUseCase::serviceName).sorted().toList();
        if (risk == Level.LOCAL) report.skip("No service tests requested at LOCAL");
        else if (services.stream().anyMatch(s -> ServiceTarget.of(s).status() == ServiceTarget.Status.EXPERIMENTAL))
            return PortableVerification.verify(report, model, services, output, risk == Level.CRITICAL, offline, getLog());
        else if (expected.isEmpty()) report.block("No generated service to test");
        else if (!TestReport.services(output).stream().map(p -> p.getFileName().toString()).sorted().toList().equals(expected))
            report.block("Generated service directories do not match this model");
        else {
            var command = offline ? "mvn -o -q clean test -Dmaven.test.failure.ignore=true" : TestReportMojo.DEFAULT_COMMAND;
            var tests = TestReportMojo.run(model, output, false, command, getLog());
            var outcomes = TestReport.outcomes(model, output);
            var issues = tests.strictIssues(output);
            var missing = tests.owners.stream().filter(o -> o.useCase() && o.scenarios().isEmpty()).count();
            if (!issues.isEmpty()) {
                issues.forEach(issue -> getLog().error(issue));
                report.fail("Failed, stale or incomplete tests. See docs/tests.md in the output");
            } else if (risk == Level.CRITICAL && (missing > 0 || tests.owners.isEmpty())) {
                report.block("CRITICAL requires scenarios for every use case and at least one scenario");
            } else {
                int passed = tests.services.stream().mapToInt(s -> s.tests().passed()).sum();
                int scenarios = tests.owners.stream().mapToInt(o -> o.scenarios().size()).sum();
                report.pass("Passing tests: " + passed + ", scenarios: " + scenarios + ", services: " + expected.size());
            }
            return outcomes;
        }
        return Map.of();
    }

    private static boolean hasProtos(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return false;
        try (var files = Files.list(folder)) {
            return files.anyMatch(p -> p.getFileName().toString().endsWith(".proto"));
        }
    }

    private Path inside(Path root, String configured) throws IOException {
        // Maven can expand project.basedir through an alias (e.g. /tmp on macOS).
        // Map that prefix alone. Resolving the whole path would hide links within the module.
        var base = basedir.toPath().toAbsolutePath().normalize();
        var input = Path.of(configured).normalize();
        var path = root.resolve(input.startsWith(base) ? base.relativize(input) : input).normalize();
        if (!path.startsWith(root) || path.equals(root)) throw new IOException("Path must be inside the module");
        for (var p = path; !p.equals(root); p = p.getParent()) {
            if (Files.isSymbolicLink(p)) throw new IOException("Expected a module path without symbolic links");
        }
        return path;
    }

    private static void rejectLinks(Path dir, boolean generated) throws IOException {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes attrs) {
                // Only prune installed dependencies of a nested npm package. Never skip
                // the output root, a top-level service, model input or documentation.
                if (generated && !dir.equals(folder) && !dir.equals(folder.getParent())
                        && folder.getFileName().toString().equals("node_modules")
                        && Files.isRegularFile(folder.resolveSibling("package.json"), LinkOption.NOFOLLOW_LINKS)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (attrs.isSymbolicLink()) throw new IOException("Symbolic link in " + dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
