package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What orchestrates is run by the engine, however the model says it — a flow, a saga or a process —
 * and what undoes a step can be called. A saga with steps written by hand is run by its subscription.
 */
@SpringBootTest
class OrchestrationsGenerationTest {

    static final Path MODEL = Path.of("src/test/resources/stores/orchestrations.yaml").toAbsolutePath();

    static {
        System.setProperty("modux.model-file", MODEL.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @TempDir
    static Path out;

    static boolean generated;

    @BeforeEach
    void generate() {
        if (generated) return;
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("proyecto", out.toString(), null, false));
        generated = true;
    }

    @Test
    void a_flow_a_saga_and_a_process_are_workflows_started_by_their_event() throws Exception {
        for (var name : java.util.List.of("AvisarDeLaCompraSaga", "Compra", "Entrega")) {
            assertThat(Files.readString(out.resolve("procesos/workflows/" + name + ".workflow.json"))).as(name)
                    .contains("\"destination\" : \"comprahecha\"");
        }
        assertThat(exists("CompraSaga.java")).as("the engine runs it: no second copy").isFalse();
        assertThat(exists("TiendaCompraHechaSubscription.java")).as("the event starts the workflow itself").isFalse();
    }

    @Test
    void what_undoes_a_step_answers_over_http() throws Exception {
        assertThat(Files.readString(out.resolve("procesos/workflows/Compra.workflow.json")))
                .contains("\"compensationStepId\" : \"sg-cobrar-compensation\"", "\"path\" : \"/v1/devolver\"");
        assertThat(file("DevolverController.java")).contains("/v1/devolver");
    }

    @Test
    void a_saga_written_by_hand_is_run_by_its_subscription_and_says_so_while_it_is_not_written() throws Exception {
        assertThat(file("TiendaCompraRaraSubscription.java")).contains("revisarLaCompraSagaSaga.execute(payload);").doesNotContain("TODO");
        assertThat(file("RevisarLaCompraSagaSaga.java")).contains("steps.process(payload);");
        assertThat(file("DefaultRevisarLaCompraSagaSteps.java")).contains("throw new UnsupportedOperationException(");
    }

    private static boolean exists(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return files.anyMatch(f -> f.endsWith(name));
        }
    }

    /** The file in one line: how it is formatted is not what is tested. */
    private static String file(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name) && !f.toString().contains("idp-catalog")).findFirst().orElseThrow())
                    .replaceAll("\\s+", " ").replace("( ", "(");
        }
    }
}
