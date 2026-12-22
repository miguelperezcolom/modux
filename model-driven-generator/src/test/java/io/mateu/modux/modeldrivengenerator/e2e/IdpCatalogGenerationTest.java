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

    private JsonNode generate(String model, String projectId, Path output) throws Exception {
        repository.loadFrom(Path.of(model).toAbsolutePath().normalize().toString());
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
        // a copy: loading a store refreshes the schema next to it, and the sample must stay as it is
        var model = tmp.resolve("model/.modux");
        try (var files = Files.walk(Path.of("../sample/biblioteca/.modux"))) {
            for (var f : (Iterable<Path>) files::iterator) {
                var target = model.resolve(Path.of("../sample/biblioteca/.modux").relativize(f).toString());
                if (Files.isDirectory(f)) Files.createDirectories(target);
                else Files.copy(f, target);
            }
        }
        var catalog = generate(model.toString(), "biblioteca", output);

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

        var md = Files.readString(output.resolve("docs/catalog.md"));
        assertThat(md).contains("## Services", "## Aggregates", "**Invariants**", "## Dependencies", "flowchart LR");

        // the browsable catalogue: a Mateu app with one listing per table, rows as TSV resources
        var app = output.resolve("catalog");
        assertThat(app.resolve("pom.xml")).exists();
        var ui = app.resolve("src/main/java/es/biblioteca/catalog/infra/in/ui");
        assertThat(Files.readString(ui.resolve("CatalogHome.java"))).contains("@UI(\"\")", "AggregatesListing aggregates;");
        assertThat(Files.readString(ui.resolve("InvariantsListing.java"))).contains("extends Crud<", "CatalogData.rows(\"invariants\", 5)");
        assertThat(Files.readString(app.resolve("src/main/resources/catalog/invariants.tsv"))).contains("IsbnObligatorio");
    }

    @Test
    void theIpaasCatalogueShowsTheWorkflowAndTheExternalSystems(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "ipaas");
        var catalog = generate("../sample/patterns/ipaas/model-driven-store.yaml", "ipaas-reservas", output);

        assertThat(catalog.path("workflows").size()).isPositive();
        var kinds = new ArrayList<String>();
        catalog.path("dependencies").forEach(d -> kinds.add(d.path("kind").asText()));
        assertThat(kinds).contains("orchestrates", "triggered-by", "uses");
    }

    @Test
    void anAggregateWithALifecycleGetsItsStateMachineAndTheCommandsThatMoveIt(@TempDir Path tmp) throws Exception {
        var output = output(tmp, "hla-booking");
        var catalog = generate("../sample/hla-booking/model-driven-store.yaml", "booking", output);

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
