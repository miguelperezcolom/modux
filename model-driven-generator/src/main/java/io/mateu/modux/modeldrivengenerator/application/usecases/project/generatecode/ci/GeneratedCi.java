package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.ci;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The checks of the CI workflow Modux writes into a generated project ({@code .github/workflows/ci.yml},
 * template {@code ci-workflow.ftl}) and the files they run with ({@code .modux/quality/}, plus
 * {@code .spectral.yaml} and {@code .gitleaks.toml} at the root, where the tools and the IDEs look for
 * them).
 *
 * <p>Every check runs unless the model's deployment lists it in {@code ciChecksOff}. The build and the
 * tests always run. The same tools, with the same configuration, check Modux's own examples
 * ({@code generated-quality/} in the Modux repository); a test keeps the two copies equal.
 */
public final class GeneratedCi {

    /** Spectral on the OpenAPI and AsyncAPI contracts: OAS, AsyncAPI, OWASP API Top 10, Modux's rules. */
    public static final String CONTRACTS = "contracts";
    /** oasdiff on pull requests: a breaking change to an OpenAPI contract fails. */
    public static final String BREAKING_CHANGES = "breaking-changes";
    /** ArchUnit: the hexagonal layering of each service. */
    public static final String ARCHITECTURE = "architecture";
    /** SpotBugs and Checkstyle, reported. */
    public static final String STATIC_ANALYSIS = "static-analysis";
    /** A CycloneDX SBOM per Maven project. */
    public static final String SBOM = "sbom";
    /** gitleaks on the whole history. */
    public static final String SECRETS = "secrets";

    /** Every check, in the order the workflow runs them. */
    public static final List<String> CHECKS = List.of(CONTRACTS, BREAKING_CHANGES, ARCHITECTURE, STATIC_ANALYSIS, SBOM, SECRETS);

    /** Classpath resource (under {@code /quality/}) → path in the generated project. */
    public static final Map<String, String> FILES = files();

    private GeneratedCi() {
    }

    private static Map<String, String> files() {
        var files = new LinkedHashMap<String, String>();
        files.put("check.sh", ".modux/quality/check.sh");
        files.put("spectral.yaml", ".spectral.yaml");
        files.put("package.json", ".modux/quality/package.json");
        files.put("package-lock.json", ".modux/quality/package-lock.json");
        files.put("ArchitectureCheck.java", ".modux/quality/ArchitectureCheck.java");
        files.put("checkstyle.xml", ".modux/quality/checkstyle.xml");
        files.put("spotbugs-exclude.xml", ".modux/quality/spotbugs-exclude.xml");
        files.put("gitleaks.toml", ".gitleaks.toml");
        return java.util.Collections.unmodifiableMap(files);
    }

    /** The ids in {@code off} that name no check (a typo in the model). */
    public static List<String> unknown(List<String> off) {
        return off == null ? List.of() : off.stream().filter(id -> !CHECKS.contains(id)).toList();
    }

    /**
     * What the template needs: one boolean per check ({@code contracts}, {@code breakingChanges},
     * {@code architecture}, {@code staticAnalysis}, {@code sbom}, {@code secrets}), {@code javaChecks}
     * (the comma-separated checks of the Java job, empty when it has none), its step title and
     * {@code ids} (every check id, for the workflow's header).
     */
    public static Map<String, Object> model(List<String> off) {
        Set<String> disabled = off == null ? Set.of() : Set.copyOf(off);
        var on = new LinkedHashMap<String, Boolean>();
        CHECKS.forEach(id -> on.put(id, !disabled.contains(id)));
        var model = new LinkedHashMap<String, Object>();
        model.put("contracts", on.get(CONTRACTS));
        model.put("breakingChanges", on.get(BREAKING_CHANGES));
        model.put("architecture", on.get(ARCHITECTURE));
        model.put("staticAnalysis", on.get(STATIC_ANALYSIS));
        model.put("sbom", on.get(SBOM));
        model.put("secrets", on.get(SECRETS));
        var java = new ArrayList<String>();
        var titles = new ArrayList<String>();
        if (on.get(ARCHITECTURE)) { java.add(ARCHITECTURE); titles.add("ArchUnit (layering)"); }
        if (on.get(STATIC_ANALYSIS)) { java.add(STATIC_ANALYSIS); titles.add("SpotBugs and Checkstyle (reported)"); }
        if (on.get(SBOM)) { java.add(SBOM); titles.add("CycloneDX SBOM"); }
        model.put("javaChecks", String.join(",", java));
        model.put("javaChecksTitle", String.join(", ", titles));
        model.put("ids", String.join(", ", CHECKS));
        return model;
    }
}
