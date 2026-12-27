package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.util.Map;

/**
 * The released versions a generated project depends on, in one place.
 *
 * <p>Every generated pom reads them from here (they are Freemarker shared variables, see
 * {@link #templateVariables()}), so a bump is one line and a test can say which release a generated
 * project builds against. They are all published on Maven Central / Docker Hub: a generated project
 * must build on a machine that has never built Mateu or EventConductor.
 */
public final class GeneratedDependencies {

    /** Mateu: the UI layer of the generated services and shells ({@code io.mateu:mateu-*}). */
    public static final String MATEU_VERSION = "3.3.3";

    /** EventConductor: the DDD base types and the workflow runtime ({@code io.mateu.workflow:*}). */
    public static final String EVENTCONDUCTOR_VERSION = "2.55.0";

    /** Spring Boot of every generated runnable: services, shells, the catalogue and the API gateway. */
    public static final String SPRING_BOOT_VERSION = "4.0.11";

    /** Spring Cloud release train matching {@link #SPRING_BOOT_VERSION} (the gateway, the stream binders). */
    public static final String SPRING_CLOUD_VERSION = "2025.1.6";

    /**
     * The checks and the token exchange of locally managed permissions ({@code io.mateu.modux:modux-permissions}).
     * Its one owner is the modux-access repository, which also deploys the Access service.
     */
    public static final String MODUX_PERMISSIONS_VERSION = "0.1.0";

    /** The Mateu renderer a UI is drawn with when it chooses no design system. */
    public static final String DEFAULT_RENDERER = "mateu-vaadin";

    private GeneratedDependencies() {}

    /**
     * The Mateu renderer artifact for a UI shell's design system. One jar serves one renderer, so
     * the design system is the dependency: {@code ORACLE_REDWOOD} is {@code mateu-redwood}, and so
     * on. Design systems Mateu has no renderer for ({@code RED_HAT}, {@code CUSTOM}) and none at all
     * fall back to the Vaadin one; the lint says so.
     */
    public static String rendererFor(String designSystem) {
        if (designSystem == null || designSystem.isBlank()) return DEFAULT_RENDERER;
        return switch (designSystem.trim().toUpperCase()) {
            case "ORACLE_REDWOOD", "REDWOOD" -> "mateu-redwood";
            case "SALESFORCE_SLDS", "SLDS" -> "mateu-slds";
            case "SAP_UI5", "SAP_FIORI", "UI5" -> "mateu-ui5";
            case "GITHUB_PRIMER", "PRIMER" -> "mateu-primer";
            default -> DEFAULT_RENDERER;
        };
    }

    /** Whether Mateu ships a renderer for this design system (false: it falls back to Vaadin). */
    public static boolean hasRenderer(String designSystem) {
        if (designSystem == null || designSystem.isBlank()) return true;
        var d = designSystem.trim().toUpperCase();
        return d.equals("VAADIN") || !rendererFor(d).equals(DEFAULT_RENDERER);
    }

    /** What every template sees: {@code ${mateuVersion}}, {@code ${eventConductorVersion}}. */
    public static Map<String, Object> templateVariables() {
        return Map.of("mateuVersion", MATEU_VERSION,
                "eventConductorVersion", EVENTCONDUCTOR_VERSION,
                "springBootVersion", SPRING_BOOT_VERSION,
                "springCloudVersion", SPRING_CLOUD_VERSION,
                "moduxPermissionsVersion", MODUX_PERMISSIONS_VERSION,
                "defaultRenderer", DEFAULT_RENDERER);
    }
}
