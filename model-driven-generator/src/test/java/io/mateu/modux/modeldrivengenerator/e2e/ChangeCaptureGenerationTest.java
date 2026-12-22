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

import static org.assertj.core.api.Assertions.assertThat;

/** A table of somebody else whose changes are captured (CDC): the connector, who runs it and who listens. */
@SpringBootTest
class ChangeCaptureGenerationTest {

    static final Path MODEL = Path.of("../sample/patterns/integraciones/model-driven-store.yaml").toAbsolutePath().normalize();

    static {
        System.setProperty("modux.model-file", MODEL.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @Test
    void the_projection_follows_the_changes_instead_of_reading_the_whole_table(@TempDir Path out, @TempDir Path dir) throws Exception {
        var model = Files.writeString(dir.resolve("model.yaml"), Files.readString(MODEL)
                .replace("name: \"PEDIDOS_ERP\",", "name: \"ventas.PEDIDOS_ERP\", changeCapture: \"POSTGRES\","));
        generate(model, out);

        var topic = "cdc.erp-legacy.ventas-pedidos-erp";
        var connector = new ObjectMapper().readTree(out.resolve("cdc/erp-legacy-postgres.json").toFile());
        assertThat(connector.get("transforms.topic1.replacement").asText()).isEqualTo(topic);
        assertThat("cdc.erp-legacy-postgres.ventas.pedidos_erp").matches(connector.get("transforms.topic1.regex").asText());
        assertThat(connector.get("database.password").asText()).as("no secret is written").isEqualTo("${env:ERP_LEGACY_DB_PASSWORD}");
        assertThat(Files.readString(out.resolve("docker-compose.yml"))).contains("connectors/erp-legacy-postgres/config", "ERP_LEGACY_DB_HOST: ${ERP_LEGACY_DB_HOST:-}")
                .doesNotContain("ERP_LEGACY_JDBC_URL");
        assertThat(file(out, "PedidosErpViewProjection.java")).contains("pedidosErpViewProjectionChanges()", "change.deleted()").doesNotContain("@Scheduled");
        assertThat(file(out, "application.yaml")).contains("destination: " + topic, "enable-dlq: true");
    }

    @Test
    void without_it_the_table_is_read_every_minute_and_nothing_else_runs(@TempDir Path out) throws Exception {
        generate(MODEL, out);

        assertThat(file(out, "PedidosErpViewProjection.java")).contains("@Scheduled");
        assertThat(out.resolve("cdc")).doesNotExist();
        assertThat(Files.readString(out.resolve("docker-compose.yml"))).doesNotContain("debezium");
    }

    private void generate(Path model, Path out) {
        try {
            repository.loadFrom(model.toString());
            generateCodeUseCase.handle(new GenerateCodeCommand("integraciones", out.toString(), null, false));
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    private static String file(Path out, String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name) && !f.toString().contains("idp-catalog")).findFirst().orElseThrow());
        }
    }
}
