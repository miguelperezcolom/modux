package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The IDP catalogue ({@code docs/design/idp-catalog.md}) of real example models: generating the
 * system writes {@code docs/catalog.json} and {@code docs/catalog.md} with its services,
 * aggregates (invariants, lifecycle, commands, events) and dependency graph. Set
 * {@code -Dmodux.idp.catalog.out=<dir>} to keep the generated systems and look at them.
 */
@SpringBootTest
class IdpCatalogGenerationTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    private static Path output(Path tmp, String name) {
        var keep = System.getProperty("modux.idp.catalog.out");
        return keep == null || keep.isBlank() ? tmp.resolve(name) : Path.of(keep, name);
    }

    private JsonNode generate(String model, String projectId, Path output, Path tmp) throws Exception {
        // a copy: loading a store refreshes the schema next to it, and the sample must stay as it is
        repository.loadFrom(SampleModels.copyOf(Path.of(model), tmp).toString());
        generateCode.handle(new GenerateCodeCommand(projectId, output.toString(), null, false));
        return new ObjectMapper().readTree(output.resolve("docs/catalog.json").toFile());
    }

    /** Generates from a copy of {@code model} (a single-file store), changed by {@code edit}. */
    private JsonNode generate(String model, String projectId, Path output,
                              java.util.function.UnaryOperator<String> edit) throws Exception {
        var copy = Files.createTempDirectory("modux-idp-model").resolve("model-driven-store.yaml");
        Files.writeString(copy, edit.apply(Files.readString(Path.of(model))));
        repository.loadFrom(copy.toString());
        generateCode.handle(new GenerateCodeCommand(projectId, output.toString(), null, false));
        return new ObjectMapper().readTree(output.resolve("docs/catalog.json").toFile());
    }

    private static List<String> texts(JsonNode array, String field) {
        var values = new ArrayList<String>();
        array.forEach(n -> values.add(n.path(field).asText()));
        return values;
    }

    @Test
    void theLibraryCatalogueListsItsAggregatesWithTheirRulesAndWhoDependsOnWhom(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "biblioteca");
        var catalog = generate("../sample/biblioteca/.modux", "biblioteca", output, tmp);

        // the keys of #121 are still there, the catalogue's next to them
        assertThat(catalog.has("apis")).isTrue();
        assertThat(catalog.has("topics")).isTrue();
        assertThat(catalog.path("catalogVersion").asInt()).isEqualTo(2);
        assertThat(texts(catalog.path("services"), "name")).contains("Biblioteca", "Avisos");

        var aggregates = catalog.path("aggregates");
        assertThat(aggregates.size()).isGreaterThanOrEqualTo(3);
        var withInvariants = new ArrayList<String>();
        aggregates.forEach(a -> { if (a.path("invariants").size() > 0) withInvariants.add(a.path("name").asText()); });
        assertThat(withInvariants).isNotEmpty();
        aggregates.forEach(a -> {
            assertThat(a.path("service").asText()).isNotBlank();
            assertThat(a.path("fields").size()).isPositive();
        });

        // avisos reacts to an event biblioteca publishes (a flow, materialized as a subscription)
        var edges = new ArrayList<String>();
        catalog.path("dependencies").forEach(d -> edges.add(d.path("from").asText() + " -" + d.path("kind").asText()
                + "-> " + d.path("to").asText()));
        assertThat(edges).contains("Avisos -consumes-> Biblioteca");

        // and the containers are drawn, the broker between the two; what is only for this machine has no environment
        assertThat(Files.readString(output.resolve("docs/architecture.md"))).contains("Biblioteca<br/>service", "Avisos<br/>PostgreSQL", "[[\"Kafka\"]]:::store", " -.->|")
                .doesNotContain("## Environments");

        var md = Files.readString(output.resolve("docs/catalog.md"));
        assertThat(md).contains("## Services", "## Aggregates", "**Invariants**", "## Dependencies", "flowchart LR");

        // the browsable catalogue: a Mateu app with one listing per table, rows as TSV resources
        var app = output.resolve("idp-catalog");
        assertThat(app.resolve("pom.xml")).exists();
        var ui = app.resolve("src/main/java/es/biblioteca/catalog/infra/in/ui");
        assertThat(Files.readString(ui.resolve("CatalogHome.java"))).contains("@UI(\"/idp-catalog\")", "AggregatesListing aggregates;");
        assertThat(Files.readString(ui.resolve("InvariantsListing.java"))).contains("extends Crud<", "CatalogData.rows(\"invariants\", 5)");
        assertThat(Files.readString(app.resolve("src/main/resources/catalog/invariants.tsv"))).contains("IsbnObligatorio");
    }

    @Test
    void theCopyOfAnAggregateIsADependencyAndNotAnEventFromOutside(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "tickets");
        var catalog = generate("../media/promo-video/app/modux", "tickets", output, tmp);

        var edges = new ArrayList<String>();
        catalog.path("dependencies").forEach(d -> edges.add(d.path("from").asText() + " " + d.path("kind").asText() + " " + d.path("to").asText() + " " + d.path("via").asText()));
        assertThat(edges).contains("Analytics consumes Sales Purchase", "Sales consumes Catalog Concert", "Catalog uses Legacy venues");
        assertThat(Files.readString(output.resolve("docs/catalog.md"))).doesNotContain("outside the system", "concertestado");
    }

    @Test
    void theIpaasCatalogueShowsTheWorkflowAndTheExternalSystems(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "ipaas");
        var catalog = generate("../sample/patterns/ipaas/model-driven-store.yaml", "ipaas-reservas", output, tmp);

        assertThat(catalog.path("workflows").size()).isPositive();
        var kinds = new ArrayList<String>();
        catalog.path("dependencies").forEach(d -> kinds.add(d.path("kind").asText()));
        assertThat(kinds).contains("orchestrates", "triggered-by", "uses");
    }

    @Test
    void theIpaasCatalogueShowsItsExternalSystemsWithTheirAclsMappingsCodeTranslationsAndPersonalData(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "ipaas-v2");
        var catalog = generate("../sample/patterns/ipaas/model-driven-store.yaml", "ipaas-reservas", output, yaml -> yaml
                // the provider's hotel codes are not ours: a LOOKUP translates them
                .replace("{id: \"r-bh-htl\", sourceFieldId: \"f-blq-hotel\", targetFieldId: \"f-hb-htl\"}",
                        "{id: \"r-bh-htl\", sourceFieldId: \"f-blq-hotel\", targetFieldId: \"f-hb-htl\", expressions: "
                                + "[{id: \"x-bh-htl\", transform: \"LOOKUP\", argument: \"MAD01=H-MAD; BCN02=H-BCN\"}]}")
                .replace("{id: \"f-conf-email\", name: \"emailCliente\", basicType: true, type: \"string\"}",
                        "{id: \"f-conf-email\", name: \"emailCliente\", basicType: true, type: \"string\", piiClassification: \"PII\"}")
                .replace("  protocol: \"REST\"\n  direction: \"OUTBOUND\"\n  gatewayId: \"gw-proveedor-hoteles\"",
                        "  protocol: \"REST\"\n  direction: \"OUTBOUND\"\n  gatewayId: \"gw-proveedor-hoteles\"\n  owner: \"equipo-proveedores\"")
                + """

                codeTables:
                - {id: "ct-tipo-habitacion", name: "TipoHabitacion", title: "Tipos de habitación", boundedContextId: "bc-reservas",
                   fields: [{id: "f-th-plazas", name: "plazas", basicType: true, type: "integer"}]}
                enums:
                - id: "Regimen"
                  values:
                  - {id: "SA", name: "Solo alojamiento"}
                  - {id: "AD", name: "Alojamiento y desayuno"}
                """);

        var hotels = find(catalog.path("externalSystems"), "Proveedor de hoteles");
        assertThat(hotels.path("owner").asText()).isEqualTo("equipo-proveedores");
        assertThat(hotels.path("gateway").asText()).isEqualTo("ProveedorHoteles");
        assertThat(hotels.path("testDouble").asText()).isEqualTo("doubles/mappings/proveedorhoteles.json");
        assertThat(texts(hotels.path("operations"), "name")).containsExactly("crearBloqueo", "liberarBloqueo");
        assertThat(hotels.path("acls").get(0).path("boundedContext").asText()).isEqualTo("AclHoteles");
        assertThat(texts(hotels.path("acls").get(0).path("mappings"), "x")).hasSize(2);
        assertThat(texts(hotels.path("usedBy"), "x")).hasSize(1);
        assertThat(hotels.path("usedBy").get(0).asText()).isEqualTo("Integraciones");

        var mapping = find(catalog.path("mappings"), "BloqueoAHotel");
        assertThat(mapping.path("externalSystems").get(0).asText()).isEqualTo("Proveedor de hoteles");
        assertThat(mapping.path("usedBy").get(0).asText()).isEqualTo("Integraciones.BloquearHabitacion");
        var lookup = catalog.path("lookups").get(0);
        assertThat(lookup.path("source").asText()).isEqualTo("hotelCodigo");
        assertThat(lookup.path("entries").get(1).path("to").asText()).isEqualTo("H-BCN");
        assertThat(lookup.has("fallback")).isFalse();

        assertThat(find(catalog.path("codeTables"), "TipoHabitacion").path("service").asText()).isEqualTo("Reservas");
        assertThat(find(catalog.path("enums"), "Regimen").path("values").get(1).asText()).isEqualTo("AD (Alojamiento y desayuno)");
        var personal = new ArrayList<String>();
        catalog.path("personalData").forEach(p -> personal.add(p.path("kind").asText() + " " + p.path("element").asText()
                + " " + p.path("field").asText()));
        assertThat(personal).contains("api-input POST /v1/confirmarreserva emailCliente");

        var steps = catalog.path("workflows").get(0).path("steps");
        assertThat(steps.get(0).path("compensation").asText()).isEqualTo("AnularFactura");
        assertThat(steps.get(1).path("dependsOn").get(0).asText()).isEqualTo("Facturar");

        var md = Files.readString(output.resolve("docs/catalog.md"));
        assertThat(md).contains("## External systems and ACLs", "### Proveedor de hoteles", "- ACL **AclHoteles** (Integraciones)",
                "### Mappings", "## Code tables", "| MAD01 | H-MAD |", "| *(any other)* | error: no equivalent |",
                "## Personal data");

        // OpenAPI per service with REST use cases, and the Backstage entities pointing at it
        assertThat(Files.readString(output.resolve("docs/openapi/Reservas.openapi.yaml")))
                .contains("openapi: \"3.0.3\"", "/v1/confirmarreserva", "ConfirmarReserva");
        var backstage = Files.readString(output.resolve("docs/backstage/catalog-info.yaml"));
        assertThat(backstage).contains("kind: \"System\"", "kind: \"Component\"", "name: \"Reservas-openapi\"",
                "$text: \"../openapi/Reservas.openapi.yaml\"", "type: \"external-system\"", "owner: \"equipo-proveedores\"");
        var docs = new com.fasterxml.jackson.dataformat.yaml.YAMLMapper().readerFor(JsonNode.class)
                .readValues(backstage).readAll();
        assertThat(docs).allSatisfy(d -> assertThat(((JsonNode) d).path("metadata").path("name").asText()).matches("[A-Za-z0-9_.-]{1,63}"));

        // and the app lists the new tables
        var ui = output.resolve("idp-catalog/src/main/java/com/ejemplos/ipaas/catalog/infra/in/ui");
        assertThat(Files.readString(ui.resolve("CatalogHome.java"))).contains("ExternalSystemsListing externalSystems;",
                "MappingsListing mappings;", "LookupsListing lookups;", "CodeTablesListing codeTables;", "PersonalDataListing personalData;");
    }

    @Test
    void theCqrsCatalogueShowsItsReadModelsTheirProjectionsAndQueryServices(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "cqrs");
        var catalog = generate("../sample/patterns/cqrs/model-driven-store.yaml", "cqrs", output, yaml -> yaml);

        var view = find(catalog.path("readModels"), "PedidosView");
        assertThat(view.path("storage").asText()).isEqualTo("Document");
        var projection = view.path("projections").get(0);
        assertThat(projection.path("source").asText()).isEqualTo("events");
        assertThat(projection.path("from").size()).isEqualTo(2);
        var queries = find(catalog.path("queryServices"), "PedidosQueries");
        assertThat(texts(queries.path("operations"), "name")).contains("getPedido", "listarPedidos");
        assertThat(Files.readString(output.resolve("docs/catalog.md"))).contains("## Read models and projections");
    }

    @Test
    void regeneratingAgainstAPublishedCatalogueListsWhatChangedAndEveryServiceHasItsScorecard(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "ipaas-v3");
        var model = "../sample/patterns/ipaas/model-driven-store.yaml";
        var first = generate(model, "ipaas-reservas", output, yaml -> yaml);
        assertThat(first.has("changeLog")).isFalse();
        // the governance scorecards come from the model's lint, one per service
        assertThat(texts(first.path("scorecards"), "service")).containsExactly("Reservas", "Integraciones");
        first.path("scorecards").forEach(s -> {
            assertThat(s.path("score").asInt()).isBetween(0, 100);
            assertThat(s.path("apisWithRoles").asText()).matches("\\d+/\\d+");
        });
        var event = find(first.path("contracts"), "ReservaConfirmada");
        assertThat(texts(event.path("response"), "name")).contains("emailCliente");

        // published: the catalogue as it is now is the baseline of the next generation
        Files.copy(output.resolve("docs/catalog.json"), output.resolve("docs/catalog.baseline.json"));
        var second = generate(model, "ipaas-reservas", output, yaml -> yaml
                .replace("  - {id: \"f-rc-email\", name: \"emailCliente\", basicType: true, type: \"string\"}\n", ""));
        assertThat(second.path("changeLog").path("baseline").asText()).isEqualTo("docs/catalog.baseline.json");
        var changes = new ArrayList<String>();
        second.path("changeLog").path("changes").forEach(c -> changes.add(c.path("level").asText() + " "
                + c.path("area").asText() + " " + c.path("element").asText() + ": " + c.path("change").asText()));
        assertThat(changes).contains("BREAKING event ReservaConfirmada: payload: field emailCliente removed",
                "BREAKING api Reservas ConfirmarReserva: response: field emailCliente removed");
        assertThat(Files.readString(output.resolve("docs/catalog.md"))).contains("## Changes since docs/catalog.baseline.json",
                "## Scorecards");
        var ui = output.resolve("idp-catalog/src/main/java/com/ejemplos/ipaas/catalog/infra/in/ui");
        assertThat(Files.readString(ui.resolve("CatalogHome.java"))).contains("ChangesListing changes;",
                "ScorecardsListing scorecards;", "ContractsListing contracts;");
    }

    private static JsonNode find(JsonNode array, String name) {
        for (var n : array) if (n.path("name").asText().equals(name)) return n;
        throw new AssertionError(name + " not in " + array);
    }

    @Test
    void anAggregateWithALifecycleGetsItsStateMachineAndTheCommandsThatMoveIt(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "hla-booking");
        var catalog = generate("../sample/hla-booking/model-driven-store.yaml", "booking", output, tmp);

        JsonNode reserva = null;
        for (var a : catalog.path("aggregates")) if (a.path("name").asText().equals("Reserva")) reserva = a;
        assertThat(reserva).isNotNull();
        assertThat(reserva.path("persistence").asText()).isEqualTo("EVENT_SOURCED");
        assertThat(texts(reserva.path("lifecycle").path("states"), "x")).hasSizeGreaterThanOrEqualTo(4);
        var transitions = reserva.path("lifecycle").path("transitions");
        assertThat(transitions.size()).isPositive();
        transitions.forEach(t -> assertThat(t.path("command").asText()).doesNotStartWith("op-"));
        assertThat(texts(catalog.path("services"), "owner")).contains("equipo reservas");

        var md = Files.readString(output.resolve("docs/catalog.md"));
        assertThat(md).contains("stateDiagram-v2", "[*] --> Pending", "Pending --> Confirmed");
    }
}
