package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class PortableReadinessTest {
    private static final Path SAMPLE = Path.of("../sample/portable/model-driven-store.yaml");

    static {
        System.setProperty("modux.model-file", SAMPLE.toAbsolutePath().toString());
    }

    @Autowired ModelLintService lint;
    @Autowired CommonFileRepository store;
    @TempDir Path temp;

    private List<LintFinding> check(String model) throws Exception {
        store.loadFrom(Files.writeString(temp.resolve("spec.yaml"), model).toString());
        return lint.lint().stream().filter(f -> f.ruleId().startsWith("portable-")).toList();
    }

    @Test
    void distinguishesGeneratedMappingsFromUnverifiedHooks() throws Exception {
        var original = Files.readString(SAMPLE);
        for (var profile : List.of("java-quarkus", "java-micronaut", "csharp-aspnetcore", "rust-axum",
                "python-fastapi", "typescript-fastify")) {
            var findings = check(original.replace("java-quarkus", profile));
            assertThat(findings).hasSize(3).allMatch(f -> f.severity() == LintSeverity.INFO);
            assertThat(findings).filteredOn("ruleId", "portable-capabilities").singleElement().satisfies(f ->
                    assertThat(f.message()).contains(profile, "database persistence", "outbox"));
            assertThat(findings).filteredOn("elementId", "format").singleElement().satisfies(f ->
                    assertThat(f.message()).contains("Public endpoint", "model mapping").doesNotContain("501"));
            assertThat(findings).filteredOn("elementId", "greet").singleElement().satisfies(f -> {
                assertThat(f.message()).contains("demo/demo-custom/", "501", "does not inspect custom code");
                if ("rust-axum".equals(profile)) assertThat(f.message()).contains("rust/Greet.rs");
            });
        }
        assertThat(check(original.replace("java-quarkus", "java-spring-boot"))).isEmpty();
    }

    @Test
    void incompleteReferencesAndUnknownProfilesDoNotInterruptCheck() throws Exception {
        var original = Files.readString(SAMPLE);
        for (var incomplete : List.of(original.replace("[messages]", "[missing]"),
                original.replace("inputModelId: person", "inputModelId: missing"),
                original.replace("name: Greet\n", "name: ''\n"))) {
            assertThat(check(incomplete)).singleElement().satisfies(f -> {
                assertThat(f.ruleId()).isEqualTo("portable-unsupported");
                assertThat(f.severity()).isEqualTo(LintSeverity.ERROR);
            });
        }
        assertThat(check(original.replace("java-quarkus", "unknown-runtime"))).isEmpty();
        assertThat(lint.lint()).anyMatch(f -> f.ruleId().equals("service-target")
                && f.severity() == LintSeverity.ERROR && f.message().contains("unknown-runtime"));
    }

    @Test
    void authorizesOnlySupportedOperationsAndRejectsUnsupportedPlans() throws Exception {
        var original = Files.readString(SAMPLE);
        var scoped = original.replaceFirst("publicAccess: true",
                "publicAccess: false\n  allowedScopes: [\"modux-access:sales:orders.view:label\"]");
        for (var profile : List.of("python-fastapi", "typescript-fastify", "java-quarkus", "java-micronaut",
                "csharp-aspnetcore", "rust-axum")) {
            var findings = check(scoped.replace("java-quarkus", profile));
            assertThat(findings).filteredOn("elementId", "format").singleElement().satisfies(f ->
                    assertThat(f.message()).contains("JWT").doesNotContain("Public endpoint"));
            assertThat(findings).filteredOn("elementId", "greet").singleElement().satisfies(f ->
                    assertThat(f.message()).contains("Public endpoint").doesNotContain("JWT"));
        }
        for (var invalid : List.of(scoped.replace("view:label", "view:count"),
                original.replace("port: 18101", "port: 18101, outboxEnabled: true"),
                original.replace("port: 18101", "port: 18101, database: postgres"))) {
            assertThat(check(invalid)).singleElement().satisfies(f -> {
                assertThat(f.ruleId()).isEqualTo("portable-unsupported");
                assertThat(f.severity()).isEqualTo(LintSeverity.ERROR);
                assertThat(f.elementId()).isEqualTo("demo");
                assertThat(f.message()).contains("cannot generate");
            });
        }
    }
}
