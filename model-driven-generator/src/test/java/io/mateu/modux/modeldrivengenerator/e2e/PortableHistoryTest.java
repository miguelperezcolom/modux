package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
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
class PortableHistoryTest {
    private static final Path SPEC = Path.of("../sample/portable/history/model-driven-store.yaml");
    private static final String FLAGS = ", persistenceType: EVENT_SOURCED, snapshotFrequency: 2";

    static {
        System.setProperty("modux.model-file", Path.of("src/test/resources/examples/hello-mapping-store.yaml").toAbsolutePath().toString());
    }

    @Autowired GenerateCodeUseCase generator;
    @Autowired CommonFileRepository store;

    private String render(Path project, String flags) throws Exception {
        Files.createDirectories(project);
        var model = Files.readString(SPEC);
        assertThat(model).containsOnlyOnce(FLAGS);
        store.loadFrom(Files.writeString(project.resolve("model.yaml"), model.replace(FLAGS, flags)).toString());
        var out = project.resolve("out");
        generator.handle(new GenerateCodeCommand("checkout", out.toString(), null, false));
        var api = new ObjectMapper().readTree(out.resolve("orders/openapi.json").toFile());
        return api.at("/paths/~1v1~1orders/post/x-modux-durable/contract").asText();
    }

    @Test
    void selectHistoryWithoutChangingTheContractWhenTuningSnapshots(@TempDir Path temp) throws Exception {
        var ordinary = render(temp.resolve("ordinary"), "");
        var snapshot = render(temp.resolve("snapshot"), FLAGS);
        var replay = render(temp.resolve("replay"), ", eventSourcingEnabled: true");
        assertThat(snapshot).matches("[a-f0-9]{64}").isNotEqualTo(ordinary).isEqualTo(replay);
        assertThat(Files.readString(temp.resolve("ordinary/out/orders/durable.sql")))
                .doesNotContain("rehydrate", "checkpoints", "restore_aggregate");
        assertThat(Files.readString(temp.resolve("snapshot/out/orders/durable.sql")))
                .contains("mx_orders.rehydrate", "INSERT INTO checkpoints", "restore_aggregate");
        assertThat(Files.readString(temp.resolve("replay/out/orders/durable.sql")))
                .contains("mx_orders.rehydrate", "restore_aggregate").doesNotContain("INSERT INTO checkpoints");
    }

    @Test
    void rejectInconsistentSettingsBeforeWriting(@TempDir Path temp) {
        for (var flags : List.of(", persistenceType: EVENT_SOURCED, snapshotFrequency: 0",
                ", eventSourcingEnabled: true, snapshotFrequency: -1",
                ", persistenceType: JPA, eventSourcingEnabled: true", ", snapshotFrequency: 1")) {
            assertThatThrownBy(() -> render(temp, flags))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Portable");
            assertThat(temp.resolve("out/orders")).doesNotExist();
        }
    }
}
