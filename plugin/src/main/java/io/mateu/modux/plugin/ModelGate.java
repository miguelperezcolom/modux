package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import org.apache.maven.plugin.logging.Log;
import org.springframework.context.ApplicationContext;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The model's coherence check, run before anything is generated: the generator's lint catalog —
 * dangling references, duplicate ids, declarations that collide once generated (two elements
 * becoming one class, two services on one port, a field named {@code class}) and the semantic
 * rules (a saga without compensation, a workflow that can loop forever…). ERROR findings stop the
 * build; warnings are printed and the build goes on; the informational ones only with {@code -X}.
 */
final class ModelGate {

    private ModelGate() {}

    /** @return the ERROR findings, already logged; empty when the model may be generated */
    static List<LintFinding> check(ApplicationContext ctx, Log log, Set<String> skipRules) {
        return check(ctx, log, skipRules, List.of(), null);
    }

    /** As above, with what was found comparing the model with the code, and leaves every finding, the skipped ones too, in {@code report} (JSON): what the editor shows. */
    static List<LintFinding> check(ApplicationContext ctx, Log log, Set<String> skipRules, List<LintFinding> ofTheCode, Path report) {
        var all = java.util.stream.Stream.concat(ctx.getBean(ModelLintService.class).lint().stream(), ofTheCode.stream()).toList();
        if (report != null) write(report, all);
        var findings = all.stream()
                .filter(f -> !skipRules.contains(f.ruleId()))
                .toList();
        for (var f : findings) {
            var line = "Modux: [" + f.ruleId() + "] " + f.elementType() + " '" + f.elementName() + "': " + f.message();
            switch (f.severity()) {
                case ERROR -> log.error(line);
                case WARNING -> log.warn(line);
                default -> log.debug(line);
            }
        }
        var errors = findings.stream().filter(f -> f.severity() == LintSeverity.ERROR).toList();
        var warnings = findings.stream().filter(f -> f.severity() == LintSeverity.WARNING).count();
        log.info("Modux: model checked — " + errors.size() + " error(s), " + warnings + " warning(s)");
        return errors;
    }

    private static void write(Path report, List<LintFinding> findings) {
        try {
            if (report.toAbsolutePath().getParent() != null) Files.createDirectories(report.toAbsolutePath().getParent());
            Files.writeString(report, new ObjectMapper().writeValueAsString(Map.of("findings", findings)));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write " + report, e);
        }
    }

    static String summary(List<LintFinding> errors) {
        return errors.size() + " error(s) in the model: fix them before generating"
                + (errors.stream().anyMatch(e -> e.ruleId().equals("service-target"))
                    ? " (a missing runtime generator cannot be skipped)"
                    : " (or -Dmodux.skipChecks=true to generate anyway)");
    }
}
