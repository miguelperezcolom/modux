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

    @Test
    void every_deployment_of_an_encrypted_outbox_asks_for_its_keyring() throws Exception {
        assertThat(Files.readString(out.resolve("docker-compose.yml")) + Files.readString(out.resolve("up.sh"))
                + Files.readString(out.resolve("deploy/k8s/prod.yaml")) + Files.readString(out.resolve("ventas/k8s/ventas.yaml")))
                .doesNotContainIgnoringCase("keyring");

        var store = Files.createTempDirectory("modux-keyring-model");
        try (var files = Files.walk(HighLevelPatternsTest.STORE)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                var copy = store.resolve(HighLevelPatternsTest.STORE.relativize(file));
                Files.createDirectories(copy.getParent());
                Files.copy(file, copy);
            }
        }
        var service = Files.list(store.resolve("services")).filter(f -> f.getFileName().toString().contains("ventas")).findFirst().orElseThrow();
        Files.writeString(service, Files.readString(service) + "\noutboxEncryptionEnabled: true\nkafkaEncryptionEnabled: true\ndatabase: ventas\n");
        repository.loadFrom(store.toString());
        var encrypted = Files.createTempDirectory("modux-keyring");
        generateCodeUseCase.handle(new GenerateCodeCommand("entradas", encrypted.toString(), null, false));

        // one file per service, never made up and never shared
        assertThat(Files.readString(encrypted.resolve("docker-compose.yml"))).containsOnlyOnce("MODUX_OUTBOX_KEYRING: /run/modux/outbox-keyring.json")
                .containsOnlyOnce("source: ${VENTAS_OUTBOX_KEYRING:?").contains("bind: {create_host_path: false}");
        assertThat(Files.readString(encrypted.resolve("up.sh"))).contains("if [ ! -r \"$VENTAS_OUTBOX_KEYRING\" ]; then",
                "MODUX_OUTBOX_KEYRING=\"$VENTAS_OUTBOX_KEYRING\" ");
        for (var manifest : new String[] {"deploy/k8s/prod.yaml", "ventas/k8s/ventas.yaml"}) {
            assertThat(Files.readString(encrypted.resolve(manifest))).containsOnlyOnce("- {name: MODUX_OUTBOX_KEYRING, value: /run/modux/keyring.json}")
                    .containsOnlyOnce("- {name: outbox-keyring, secret: {secretName: ventas-outbox-keyring, defaultMode: 0440}}");
        }
        assertThat(Files.readString(encrypted.resolve("deploy/targets.json"))).contains("ventas-outbox-keyring", "kafkaTlsServices");

        // the Kafka keyring is one for the system, and plaintext is allowed on this machine only
        assertThat(Files.readString(encrypted.resolve("docker-compose.yml"))).containsOnlyOnce("source: ${MODUX_WIRE_KEYRING:?")
                .containsOnlyOnce("MODUX_WIRE_ALLOW_PLAINTEXT: \"true\"");
        assertThat(Files.readString(encrypted.resolve("up.sh"))).contains("MODUX_WIRE_ALLOW_PLAINTEXT=true java -jar");
        assertThat(Files.readString(encrypted.resolve("ventas/k8s/ventas.yaml"))).contains("secretName: modux-wire-keyring")
                .doesNotContain("ALLOW_PLAINTEXT");
    }
}
