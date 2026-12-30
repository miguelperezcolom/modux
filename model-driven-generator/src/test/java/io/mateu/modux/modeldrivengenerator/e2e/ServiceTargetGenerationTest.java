package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ServiceTarget;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.service.vo.ServiceId;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.ServiceFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ServiceTargetGenerationTest {
    private static final Path MODEL = Path.of("src/test/resources/examples/hello-mapping-store.yaml");

    static {
        System.setProperty("modux.model-file", MODEL.toAbsolutePath().toString());
    }

    @Autowired GenerateCodeUseCase generator;
    @Autowired ModelLintService lint;
    @Autowired CommonFileRepository store;
    @Autowired ServiceFileRepository services;

    @Test
    void portableHooksAndProposalsSurviveEveryTargetChange(@TempDir Path temp) throws Exception {
        var model = Files.copy(Path.of("../sample/portable/model-driven-store.yaml"), temp.resolve("spec.yaml"));
        store.loadFrom(model.toString());
        var output = temp.resolve("out");
        var command = new GenerateCodeCommand("showcase", output.toString(), null, false);
        var service = store.findById("demo", ServiceEntity.class).orElseThrow();
        String contract = null;
        var hooks = new java.util.LinkedHashMap<Path, String>();
        for (var profile : List.of("java-quarkus", "java-micronaut", "csharp-aspnetcore", "rust-axum",
                "python-fastapi", "typescript-fastify", "java-quarkus")) {
            store.save(service.toBuilder().targetProfile(profile).build());
            generator.handle(command);
            var backend = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.PortableBackend.of(profile);
            var root = output.resolve("demo");
            var hook = root.resolve(backend.hook("demo", profile, "Greet"));
            for (var path : backend.files().values()) assertThat(root.resolve(path)).isRegularFile();
            assertThat(Files.readString(root.resolve(".modux/portable.json"))).contains(profile, "Greet", "/v1/format");
            var document = Files.readString(root.resolve("openapi.json"));
            if (contract == null) contract = document;
            assertThat(document).isEqualTo(contract);
            var api = new com.fasterxml.jackson.databind.ObjectMapper().readTree(document);
            assertThat(api.path("openapi").asText()).isEqualTo("3.1.0");
            var catalog = new com.fasterxml.jackson.databind.ObjectMapper().readTree(output.resolve("docs/catalog.json").toFile());
            assertThat(catalog.path("apis").size()).isEqualTo(2);
            for (var entry : catalog.path("apis")) {
                assertThat(entry.path("method").asText()).isEqualTo("POST");
                var operation = api.path("paths").path(entry.path("path").asText()).path("post");
                assertThat(operation.path("operationId").asText()).isEqualTo(entry.path("useCase").asText());
            }
            assertThat(output.resolve("idp-catalog")).doesNotExist();
            var format = api.at("/paths/~1v1~1format/post");
            assertThat(format.path("operationId").asText()).isEqualTo("FormatItem");
            assertThat(format.path("responses").has("500")).isFalse();
            assertThat(format.path("responses").has("501")).isFalse();
            assertThat(api.at("/paths/~1v1~1greet/post/responses/500/description").asText())
                    .isEqualTo("Invalid custom response");
            assertThat(api.at("/paths/~1v1~1greet/post/responses/501").has("description")).isTrue();
            if (!hooks.containsKey(hook)) {
                assertThat(Files.mismatch(root.resolve(".modux/scaffolds/Greet.txt"), hook)).isEqualTo(-1);
                hooks.put(hook, "Reviewed " + profile);
                Files.writeString(hook, hooks.get(hook));
                var proposal = root.resolve(".modux/proposals/" + profile + "/Greet.txt");
                Files.createDirectories(proposal.getParent());
                Files.writeString(proposal, "candidate");
                hooks.put(proposal, "candidate");
            }
            var manifest = Files.readString(output.resolve(".modux/generated-manifest.json"));
            assertThat(manifest).contains("demo/openapi.json").doesNotContain("demo-custom/", "proposals/");
            for (var entry : hooks.entrySet()) assertThat(Files.readString(entry.getKey())).isEqualTo(entry.getValue());
        }
        assertThat(hooks).hasSize(12);
        assertThat(output.resolve("demo/main.ts")).doesNotExist();
    }

    @Test
    void portableClassificationsSurviveMappingAndRequirePrivateOutputs(@TempDir Path temp) throws Exception {
        var original = Files.readString(Path.of("../sample/portable/model-driven-store.yaml"));
        var model = temp.resolve("spec.yaml");
        var out = temp.resolve("out");
        var command = new GenerateCodeCommand("showcase", out.toString(), null, false);
        var input = original.replace("name: label,", "name: label, piiClassification: SENSITIVE,");
        var both = input.replace("name: title,", "name: title, piiClassification: SENSITIVE,");
        var custom = original.replace("name: message,", "name: message, piiClassification: PII,");
        for (String profile : List.of("java-quarkus", "java-micronaut", "csharp-aspnetcore", "rust-axum",
                "python-fastapi", "typescript-fastify")) {
            for (String invalid : List.of(input, input.replace("sourceFieldId: label, ", ""), both, custom,
                    original.replace("name: count,", "name: count, piiClassification: PII,"))) {
                store.loadFrom(Files.writeString(model, invalid.replace("java-quarkus", profile)).toString());
                assertThatThrownBy(() -> generator.handle(command)).isInstanceOf(IllegalArgumentException.class)
                        .hasMessageContaining("classifi");
                assertThat(out).doesNotExist();
            }
        }
        var secured = both.replace("java-quarkus", "python-fastapi").replaceFirst("publicAccess: true",
                "publicAccess: false\n  allowedScopes: [\"modux-access:sales:orders.view:*\"]");
        store.loadFrom(Files.writeString(model, secured.replace("title, piiClassification: SENSITIVE",
                "title, piiClassification: PII")).toString());
        assertThatThrownBy(() -> generator.handle(command)).hasMessageContaining("preserve the data classification");
        store.loadFrom(Files.writeString(model, secured).toString());
        generator.handle(command);
        var api = new com.fasterxml.jackson.databind.ObjectMapper().readTree(out.resolve("demo/openapi.json").toFile());
        var operation = api.at("/paths/~1v1~1format/post");
        assertThat(operation.at("/responses/200/content/application~1json/schema/properties/title/x-modux-classification")
                .asText()).isEqualTo("SENSITIVE");
        assertThat(operation.at("/requestBody/content/application~1json/schema/properties/label/x-modux-classification")
                .asText()).isEqualTo("SENSITIVE");
    }

    @Test
    void portableAccessIsExplicitAndRejectsUnsupportedPoliciesBeforeWriting(@TempDir Path temp) throws Exception {
        var original = Files.readString(Path.of("../sample/portable/model-driven-store.yaml"));
        var scoped = original.replaceFirst("publicAccess: true",
                "publicAccess: false\n  allowedScopes: [\"modux-access:sales:orders.view:label\"]");
        var model = temp.resolve("spec.yaml");
        var out = temp.resolve("out");
        var command = new GenerateCodeCommand("showcase", out.toString(), null, false);
        var python = scoped.replace("java-quarkus", "python-fastapi");
        for (var invalid : List.of(scoped.replace("java-quarkus", "java-spring-boot"),
                python.replace("view:label", "view:count"), python.replace("view:label", "view:unknown"),
                python.replace("publicAccess: false", "publicAccess: true"),
                python.replace("publicAccess: false", "publicAccess: false\n  permissionId: perm-orders-view"),
                python.replace("modux-access:sales:orders.view:label", "unmapped"))) {
            store.loadFrom(Files.writeString(model, invalid).toString());
            assertThatThrownBy(() -> generator.handle(command)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Portable service");
            assertThat(out).doesNotExist();
        }
        for (var profile : List.of("java-quarkus", "java-micronaut", "rust-axum", "csharp-aspnetcore", "typescript-fastify")) {
            store.loadFrom(Files.writeString(model, scoped.replace("java-quarkus", profile)).toString());
            generator.handle(command);
            var backend = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.PortableBackend.of(profile);
            var guard = out.resolve("demo").resolve(backend.accessFile());
            assertThat(Files.readString(guard)).contains("MODUX_PUBLIC_KEY", "MODUX_PERMISSIONS", "orders.view");
            store.loadFrom(Files.writeString(model, original.replace("java-quarkus", profile)).toString());
            generator.handle(command);
            assertThat(guard).doesNotExist();
        }
        store.loadFrom(Files.writeString(model, python).toString());
        assertThat(lint.lint()).noneMatch(f -> f.ruleId().equals("no-authorization-declared"));
        generator.handle(command);
        var root = out.resolve("demo");
        assertThat(root.resolve("modux_access.py")).isRegularFile();
        var api = new com.fasterxml.jackson.databind.ObjectMapper().readTree(root.resolve("openapi.json").toFile());
        assertThat(api.at("/paths/~1v1~1format/post/security/0/gateway").isArray()).isTrue();
        assertThat(api.at("/paths/~1v1~1greet/post/security").toString()).isEqualTo("[]");
        store.loadFrom(Files.writeString(model, original.replace("java-quarkus", "python-fastapi")).toString());
        generator.handle(command);
        assertThat(root.resolve("modux_access.py")).doesNotExist();
        assertThat(Files.readString(root.resolve("requirements.txt"))).doesNotContain("PyJWT");
    }

    @Test
    void visualTemplatesResolveExactlyOneInputWithoutAnExplicitSource(@TempDir Path temp) throws Exception {
        var original = Files.readString(Path.of("../sample/portable/model-driven-store.yaml"));
        var visual = original.replace("sourceFieldId: label, ", "");
        var command = new GenerateCodeCommand("showcase", temp.resolve("out").toString(), null, false);
        var model = temp.resolve("spec.yaml");
        for (var invalid : List.of(visual.replace("{label}", "{missing}"), visual.replace("{label}", "{label}{active}"),
                visual.replace("{label}", "{label}{label}"), visual.replace("sourceFieldId: count, ", ""),
                original.replace("sourceFieldId: label", "sourceFieldId: missing"))) {
            store.loadFrom(Files.writeString(model, invalid).toString());
            assertThatThrownBy(() -> generator.handle(command)).isInstanceOf(IllegalArgumentException.class);
            assertThat(temp.resolve("out")).doesNotExist();
        }
        var plan = temp.resolve("out/demo/.modux/portable.json");
        store.loadFrom(Files.writeString(model, original).toString());
        generator.handle(command);
        var expected = Files.readString(plan);
        store.loadFrom(Files.writeString(model, visual).toString());
        generator.handle(command);
        assertThat(Files.readString(plan)).isEqualTo(expected);
    }

    @Test
    void portableProfilesNeverDropPoliciesOrExpressions(@TempDir Path temp) throws Exception {
        var original = Files.readString(Path.of("../sample/portable/model-driven-store.yaml"));
        var out = temp.resolve("out");
        var command = new GenerateCodeCommand("showcase", out.toString(), null, false);
        for (var invalid : List.of(original.replace("publicAccess: true", "publicAccess: false"),
                original.replace("  publicAccess: true", "  publicAccess: true\n  allowedRoles: [operator]"),
                original.replace("type: NotBlank", "type: Email"), original.replace("transform: TEMPLATE", "transform: UPPER"),
                original.replace("type: Custom", "type: SaveAggregate"),
                // worked out or numbered by the Java service only
                original.replace("name: total, basicType: true", "name: total, computed: \"1 + 1\", basicType: true"),
                original.replace("name: title, basicType: true", "name: title, numbering: {pattern: \"A-{n}\"}, basicType: true"),
                // they point at the module and the module does not list them
                original + "queryServices:\n- {id: q, name: Lookup, boundedContextId: notifications}\n",
                original + "integrationEvents:\n- {id: e, name: Notified, boundedContextId: notifications, topicName: notified}\n",
                original + "apis:\n- {id: a, name: Extra, operations: [{id: o, name: Extra, httpMethod: POST, path: /v1/extra, targetBoundedContextId: notifications, targetUseCaseId: greet}]}\n")) {
            var model = Files.writeString(temp.resolve("spec.yaml"), invalid);
            store.loadFrom(model.toString());
            assertThatThrownBy(() -> generator.handle(command)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Portable service");
            assertThat(out).doesNotExist();
        }
    }

    @Test
    void explicitAndLegacySpringTargetsProduceTheSameService(@TempDir Path temp) throws Exception {
        var model = Files.copy(MODEL, temp.resolve("model.yaml"));
        store.loadFrom(model.toString());
        var output = temp.resolve("out");
        var command = new GenerateCodeCommand("hola", output.toString(), null, true);
        assertThat(generator.targetPlan("hola")).containsExactly(new ServiceTarget("svc-hola",
                List.of("mod-saludos-main"), "java-spring-boot", true, ServiceTarget.Status.SUPPORTED));
        generator.handle(command);
        var pom = output.resolve("hola/pom.xml");
        var original = Files.readString(pom);
        store.save(store.findById("svc-hola", ServiceEntity.class).orElseThrow()
                .toBuilder().targetProfile("java-spring-boot").build());
        assertThat(generator.targetPlan("hola").getFirst().defaulted()).isFalse();
        generator.handle(command);
        assertThat(Files.readString(pom)).isEqualTo(original);
    }

    @Test
    void aLaterUnsupportedServiceLeavesTheEntireOutputUntouched(@TempDir Path temp) throws Exception {
        var model = Files.writeString(temp.resolve("model.yaml"), """
                projects:
                - {id: shop, name: Shop, packageName: com.example.shop, gitRepository: local, serviceIds: [first, second]}
                services:
                - {id: first, name: First, port: 8100}
                - {id: second, name: Second, port: 8101, targetProfile: unknown-runtime}
                """);
        store.loadFrom(model.toString());
        assertThat(lint.lint()).anyMatch(f -> f.ruleId().equals("service-target") && f.elementId().equals("second")
                && f.severity() == LintSeverity.ERROR && f.message().contains("unknown-runtime"));
        var out = Files.createDirectory(temp.resolve("out"));
        var rootPom = Files.writeString(out.resolve("pom.xml"), "previous build");
        for (boolean sourceOnly : List.of(true, false)) {
            assertThatThrownBy(() -> generator.handle(new GenerateCodeCommand("shop", out.toString(), null, sourceOnly)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("second").hasMessageContaining("unknown-runtime");
            assertThat(Files.readString(rootPom)).isEqualTo("previous build");
            try (var files = Files.list(out)) {
                assertThat(files.toList()).containsExactly(rootPom);
            }
        }
    }

    @Test
    void domainSavesAndYamlConversionKeepTheRequestedTarget(@TempDir Path temp) throws Exception {
        var model = Files.writeString(temp.resolve("model.yaml"), Files.readString(MODEL)
                .replace("port: 8080", "port: 8080\n  targetProfile: rust-axum"));
        store.loadFrom(model.toString());
        services.save(services.findById(new ServiceId("svc-hola")).orElseThrow());
        var dir = temp.resolve("modux");
        store.splitTo(dir);
        store.loadFrom(dir.toString());
        var merged = temp.resolve("merged.yaml");
        store.mergeTo(merged);
        store.loadFrom(merged.toString());
        assertThat(generator.targetPlan("hola").getFirst().profile()).isEqualTo("rust-axum");
    }

    @Test
    void unsupportedTargetsAndTyposNeverFallBackToSpring() {
        for (var profile : List.of("unknown-runtime", "java-spring", "")) {
            var service = ServiceEntity.builder().id("test").targetProfile(profile).build();
            assertThatThrownBy(() -> ServiceTarget.requireSupported(List.of(service)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("targetProfile");
        }
    }
}
