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
 * A whole model inside another (the address of an order) keeps its name and travels whole; the model
 * of an aggregate (its customer) is a reference to it, and is called {@code …Id} everywhere.
 */
@SpringBootTest
class StructuredFieldsGenerationTest {

    static final Path MODEL = Path.of("src/test/resources/stores/structured-fields.yaml").toAbsolutePath();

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
    void the_use_case_takes_it_whole_and_a_reference_by_its_id() throws Exception {
        assertThat(file("PedirEnvioCommand.java")).contains("LenientJsonText.class)").contains("String destino,", "String clienteId").doesNotContain("destinoId");
        assertThat(file("EtiquetarResult.java")).contains("String destino").doesNotContain("destinoId");
        assertThat(file("LenientJsonText.java")).contains("context.readTree(parser).toString()");
    }

    @Test
    void the_aggregate_keeps_what_the_command_brings() throws Exception {
        assertThat(file("PedirEnvioUseCase.java"))
                .contains("Envio.of(command.referencia(), command.destino())")
                .contains("(command.referencia(), command.destino(), command.clienteId(), command.bultos())");
        assertThat(file("V1__baseline.sql")).as("no 255 characters for a whole model").contains("col_destino text");
    }

    @Test
    void the_event_sends_it_as_an_object_and_the_workflow_carries_it() throws Exception {
        assertThat(file("EnvioPedidoKafkaPublisher.java")).contains("List.of(\"destino\", \"bultos\")", "items.isContainerNode()");
        assertThat(Files.readString(out.resolve("procesos/workflows/HacerEtiqueta.workflow.json")))
                .contains("\"destino\" : \"${destino}\"", "\"clienteId\" : \"${clienteId}\"", "\"destino\" : \"body.destino\"");
    }

    @Test
    void the_contract_says_what_it_is() throws Exception {
        var contract = Files.readString(out.resolve("docs/openapi/Envios.openapi.yaml"));

        assertThat(contract).contains("destino:\n          $ref: \"#/components/schemas/Direccion\"", "clienteId:");
        assertThat(contract).contains("    Direccion:\n");
    }

    @Test
    void a_view_keeps_it_whole_and_hears_of_it() throws Exception {
        assertThat(file("PedidoVistoReadModel.java")).contains("String destino, String bultos, String clienteId").doesNotContain("destinoId", "bultosId");
        assertThat(file("PedidosVistosProjection.java")).contains("setDestino(Payloads.text(Payloads.get(payload, \"destino\")))", "setClienteId(");
        assertThat(file("PedidoVistoListing.java")).as("a row of a listing has no room for it").contains("String referencia").doesNotContain("destino", "bultos");
        try (var files = Files.walk(out)) {
            assertThat(files.filter(f -> f.endsWith("application.yaml")).toList())
                    .as("on the topic the event is written to").anyMatch(f -> f.toFile().exists() && contents(f).contains("destination: envios.pedido.v1"));
        }
        var contract = Files.readString(out.resolve("docs/openapi/Envios.openapi.yaml"));
        assertThat(contract).contains("  /v1/pedidos/{id}:", "$ref: \"#/components/schemas/EnvioDto\"", "description: \"A Direccion, as JSON.\"");
    }

    private static String contents(java.nio.file.Path file) {
        try {
            return Files.readString(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void the_form_asks_for_its_parts() throws Exception {
        assertThat(file("PedirEnvioPage.java"))
                .contains("@Label(\"Destino: calle\") String destinoCalle;")
                .contains("\"calle\", destinoCalle", "\"piso\", destinoPiso", "Integer destinoPiso;");
        assertThat(file("EnvioViewModel.java")).as("and so does the screen of what is stored")
                .contains("needed(\"destino\", whole(\"calle\", destinoCalle").contains("destinoDesde = part(dto.destino(), \"desde\", java.time.LocalDate::parse)");
    }

    @Test
    void another_system_gets_an_object_and_may_answer_one() throws Exception {
        assertThat(file("TransportistaTarifaClient.java"))
                .contains("@com.fasterxml.jackson.annotation.JsonRawValue String destino")
                .contains("LenientJsonText.class) String destino");
    }

    /** The file in one line: how it is formatted is not what is tested. */
    private static String file(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name) && !f.toString().contains("idp-catalog")).findFirst().orElseThrow())
                    .replaceAll("\\s+", " ").replace("( ", "(");
        }
    }
}
