package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GeneratedDependencies;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a generated system runs with in a cluster: non-root, read-only images with no service
 * account token, network policies that let only the expected callers in, versioned tags; and an
 * API gateway on the same Spring Boot as the services. Generation only («Entradas»).
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DeploymentHardeningGenerationTest {

    @Autowired GenerateCodeUseCase generateCodeUseCase;
    @Autowired CommonFileRepository repository;

    Path out;

    @BeforeAll
    void generate() throws Exception {
        repository.loadFrom(HighLevelPatternsTest.STORE.toString());
        out = Files.createTempDirectory("modux-hardening");
        generateCodeUseCase.handle(new GenerateCodeCommand("entradas", out.toString(), null, false));
    }

    @Test
    void the_environment_manifest_runs_every_pod_locked_down() throws Exception {
        var yaml = Files.readString(out.resolve("deploy/k8s/prod.yaml"));
        assertThat(yaml).contains("automountServiceAccountToken: false", "runAsNonRoot: true", "runAsUser: 10001",
                "seccompProfile: {type: RuntimeDefault}", "allowPrivilegeEscalation: false",
                "readOnlyRootFilesystem: true", "capabilities: {drop: [ALL]}", "- {name: tmp, mountPath: /tmp}",
                "runAsUser: 70", "runAsUser: 1000");
        // one pod spec per runnable, each with its own securityContext
        var deployments = yaml.split("kind: Deployment", -1).length - 1;
        assertThat(yaml.split("runAsUser: 10001", -1).length - 1).isEqualTo(deployments);
        assertThat(yaml).doesNotContain(":latest");
    }

    @Test
    void only_the_expected_callers_reach_each_pod() throws Exception {
        var yaml = Files.readString(out.resolve("deploy/k8s/prod.yaml"));
        assertThat(yaml).contains("name: default-deny-ingress", "podSelector: {}\n  policyTypes: [Ingress]",
                "podSelector: {matchLabels: {app: postgres}}", "- from: [{podSelector: {matchLabels: {modux.io/kind: service}}}]\n      ports: [{port: 5432}]",
                "labels: {app: gateway, modux.io/kind: gateway}");
    }

    @Test
    void the_per_service_manifest_and_the_image_agree_on_a_numeric_non_root_user() throws Exception {
        var k8s = Files.readString(out.resolve("ventas/k8s/ventas.yaml"));
        assertThat(k8s).contains("runAsUser: 10001", "readOnlyRootFilesystem: true", "automountServiceAccountToken: false",
                "kind: NetworkPolicy").doesNotContain(":latest");
        assertThat(Files.readString(out.resolve("ventas/Dockerfile"))).contains("--uid 10001", "USER 10001:10001");
    }

    @Test
    void the_gateway_runs_on_the_services_spring_boot() throws Exception {
        var gateway = Files.readString(out.resolve("gateway/pom.xml"));
        var service = Files.readString(out.resolve("ventas/pom.xml"));
        assertThat(gateway).contains("<version>" + GeneratedDependencies.SPRING_BOOT_VERSION + "</version>",
                "<spring-cloud.version>" + GeneratedDependencies.SPRING_CLOUD_VERSION + "</spring-cloud.version>")
                .doesNotContain("3.5.7");
        assertThat(service).contains("<version>" + GeneratedDependencies.SPRING_BOOT_VERSION + "</version>",
                "<version>" + GeneratedDependencies.SPRING_CLOUD_VERSION + "</version>");
    }
}
