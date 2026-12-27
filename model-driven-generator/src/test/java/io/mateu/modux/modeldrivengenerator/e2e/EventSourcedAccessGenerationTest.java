package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An event-sourced aggregate keeps its scope and access policies like any other: its repository
 * judges every read, write and delete on the state snapshot through the aggregate's Access.
 */
@SpringBootTest
class EventSourcedAccessGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/tenancy.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void anEventSourcedAggregateIsScopedAndGuardedToo(@TempDir Path tmp) throws Exception {
        var model = tmp.resolve("tenancy-es.yaml");
        Files.writeString(model, Files.readString(MODEL).replace(
                "{id: \"agg-vehicle\", name: \"Vehicle\", modelId: \"model-vehicle\", dataAccess: \"JPA\"}",
                "{id: \"agg-vehicle\", name: \"Vehicle\", modelId: \"model-vehicle\", dataAccess: \"JPA\", persistenceType: \"EVENT_SOURCED\"}"));
        var output = tmp.resolve("out");
        try {
            repository.loadFrom(model.toString());
            generateCode.handle(new GenerateCodeCommand("rental", output.toString(), null, false));
        } finally {
            repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        }

        try (var files = Files.walk(output)) {
            var migration = files.filter(f -> f.endsWith("V1__baseline.sql")).findFirst().orElseThrow();
            assertThat(flat(Files.readString(migration))).contains(
                    "CREATE UNIQUE INDEX IF NOT EXISTS ux_vehicle_event_sequence ON vehicle_event (aggregate_id, sequence_number)");
        }
        var appender = flat(read(output, "VehicleEventAppender.java"));
        assertThat(appender).contains("protection.protect(", "protection::open");
        assertThat(read(output, "VehicleEventProtection.java")).contains("modux.event-store.mode", "AES/GCM/NoPadding");
        assertThat(appender).contains("sequence == null || sequence != expected", "Invalid Vehicle event sequence");
        assertThat(flat(read(output, "VehicleTest.java"))).contains("new VehicleEventCodec(", "mock(VehicleAccess.class)",
                "replaysTheSameOrderedPayloadsAcrossRepositoryInstances", "rejectsBrokenHistoryBeforeFoldingOrAppending");
        var esRepo = flat(read(output, "VehicleEventSourcedRepository.java"));
        assertThat(esRepo).contains("final VehicleAccess access;",
                "if (current.isPresent() && !access.visible(current.get())) { return Optional.empty();",
                "repository.findAll().stream().filter(access::visible)",
                "access.prepare(entity,",
                "forEach(access::checkVisible)");
        assertThat(flat(read(output, "VehicleAccess.java"))).contains("if (!scopes.canSee(e.scope())) { return false;",
                "(blank(e.getRegion()) || subject(\"regions\").has(e.getRegion()))");
        assertThat(read(output, "VehicleEntity.java")).contains("public void assignScope(String scope)");
        assertThat(flat(read(output, "VehicleDBQueryService.java"))).contains(".filter(access::visible)");
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".");
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
