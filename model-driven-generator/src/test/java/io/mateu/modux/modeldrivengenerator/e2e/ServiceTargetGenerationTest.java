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
                - {id: second, name: Second, port: 8101, targetProfile: java-quarkus}
                """);
        store.loadFrom(model.toString());
        assertThat(lint.lint()).anyMatch(f -> f.ruleId().equals("service-target") && f.elementId().equals("second")
                && f.severity() == LintSeverity.ERROR && f.message().contains("java-quarkus"));
        var out = Files.createDirectory(temp.resolve("out"));
        var rootPom = Files.writeString(out.resolve("pom.xml"), "previous build");
        for (boolean sourceOnly : List.of(true, false)) {
            assertThatThrownBy(() -> generator.handle(new GenerateCodeCommand("shop", out.toString(), null, sourceOnly)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("second").hasMessageContaining("java-quarkus");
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
        for (var profile : List.of("rust-axum", "csharp-aspnetcore", "java-quarkus", "java-micronaut", "java-spring", "")) {
            var service = ServiceEntity.builder().id("test").targetProfile(profile).build();
            assertThatThrownBy(() -> ServiceTarget.requireSupported(List.of(service)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("targetProfile");
        }
    }
}
