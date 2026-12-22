package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.ci;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GeneratedCiTest {

    /** Each file the generator copies into a project ↔ the one Modux's own CI checks the examples with. */
    static final Map<String, String> SAME_AS = Map.of(
            "spectral.yaml", "spectral/modux.spectral.yaml",
            "package.json", "package.json",
            "package-lock.json", "package-lock.json",
            "ArchitectureCheck.java", "java/ArchitectureCheck.java",
            "checkstyle.xml", "java/checkstyle.xml",
            "spotbugs-exclude.xml", "java/spotbugs-exclude.xml",
            "gitleaks.toml", "security/gitleaks.toml");

    @Test
    void every_check_runs_by_default() {
        var model = GeneratedCi.model(List.of());
        for (var key : List.of("contracts", "breakingChanges", "architecture", "staticAnalysis", "sbom", "secrets")) {
            assertEquals(true, model.get(key), key);
        }
        assertEquals("architecture,static-analysis,sbom", model.get("javaChecks"));
        assertEquals("contracts, breaking-changes, architecture, static-analysis, sbom, secrets", model.get("ids"));
    }

    @Test
    void a_check_the_model_leaves_out_does_not_run() {
        var model = GeneratedCi.model(List.of("secrets", "static-analysis", "breaking-changes"));
        assertEquals(false, model.get("secrets"));
        assertEquals(false, model.get("breakingChanges"));
        assertEquals(true, model.get("contracts"));
        assertEquals("architecture,sbom", model.get("javaChecks"));
        assertEquals("ArchUnit (layering), CycloneDX SBOM", model.get("javaChecksTitle"));

        var none = GeneratedCi.model(List.of("architecture", "static-analysis", "sbom"));
        assertEquals("", none.get("javaChecks"));
    }

    @Test
    void an_unknown_id_is_reported() {
        assertEquals(List.of("secret"), GeneratedCi.unknown(List.of("secret", "sbom")));
        assertEquals(List.of(), GeneratedCi.unknown(null));
    }

    @Test
    void every_file_has_its_resource() {
        for (var resource : GeneratedCi.FILES.keySet()) {
            assertNotNull(GeneratedCi.class.getResource("/quality/" + resource), resource);
        }
    }

    @Test
    void the_copies_match_what_checks_the_examples() throws Exception {
        var quality = Path.of("..", "generated-quality");
        for (var e : SAME_AS.entrySet()) {
            var resource = Path.of("src/main/resources/quality", e.getKey());
            assertEquals(Files.readString(quality.resolve(e.getValue())), Files.readString(resource),
                    "src/main/resources/quality/" + e.getKey() + " differs from generated-quality/" + e.getValue()
                            + ": change both");
        }
    }
}
