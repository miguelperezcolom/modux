package io.mateu.modux.modeldrivengenerator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Kafka is deployed when something sends or reads messages, code written by hand included, and only then. */
@SpringBootTest
class BrokerOnlyIfUsedTest {

    private static final Path EXAMPLES = Path.of("src", "test", "resources", "examples");
    private static final List<String> FILES = List.of("docker-compose.yml", "docker-compose.host-ports.yml", "up.sh", "deploy/k8s/dev.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void a_system_without_messages_has_none_until_somebody_writes_code_that_sends_one(@TempDir Path tmp) throws Exception {
        repository.loadFrom(Files.copy(EXAMPLES.resolve("hello-mapping-store.yaml"), tmp.resolve("store.yaml")).toAbsolutePath().toString());
        repository.save(new ObjectMapper().readValue("""
                {"id":"%s","environments":[{"environment":"DEV","deployTarget":"KUBERNETES"}]}
                """.formatted(DeploymentEntity.idFor("hola")), DeploymentEntity.class));
        var out = tmp.resolve("out");

        generate(out);
        for (var file : FILES) {
            // up.sh still removes the container an earlier version left running
            var text = Files.readString(out.resolve(file)).replaceAll("docker rm -f .*", "");
            assertThat(text).as(file).doesNotContainIgnoringCase("kafka").doesNotContain("zookeeper").contains("postgres");
        }

        Path custom;
        try (var files = Files.walk(out)) {
            custom = files.filter(f -> f.toString().endsWith("-custom") && Files.isDirectory(f)).findFirst().orElseThrow();
        }
        Files.writeString(Files.createDirectories(custom.resolve("src/main/java/com/acme")).resolve("Announcer.java"),
                "package com.acme;\n\nimport org.springframework.cloud.stream.function.StreamBridge;\n\nrecord Announcer(StreamBridge bridge) {}\n");
        generate(out);
        for (var file : FILES) assertThat(Files.readString(out.resolve(file))).as(file).containsIgnoringCase("kafka:");
        assertThat(Files.readString(out.resolve("docker-compose.host-ports.yml"))).contains("- \"127.0.0.1:29092:29092\"");
        assertThat(Files.readString(out.resolve("docker-compose.yml"))).doesNotContain("29092:29092");
    }

    private void generate(Path out) throws Exception {
        generateCode.handle(new GenerateCodeCommand("hola", out.toString(), null, false));
    }
}
