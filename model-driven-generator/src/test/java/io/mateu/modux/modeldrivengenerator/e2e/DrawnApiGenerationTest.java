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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** An API drawn by hand (not the one an aggregate gets) is served: its use cases and its queries. */
@SpringBootTest
class DrawnApiGenerationTest {

    static final Path MODEL = Path.of("../sample/patterns/cqrs/model-driven-store.yaml").toAbsolutePath().normalize();

    static {
        System.setProperty("modux.model-file", MODEL.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @Test
    void every_context_serves_the_operations_whose_target_it_owns(@TempDir Path out) throws Exception {
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("cqrs", out.toString(), null, true));

        var write = controller(out, "ventaswrite");
        assertThat(write).contains("@PostMapping(\"/pedidos\")", "crearPedidoUseCase.handle(command)").doesNotContain("@GetMapping");
        // a create needs no address check: there is no record yet, and nothing helper-only is left unused
        assertThat(write).doesNotContain("sameRecord(");

        // the event of a creation carries what its model says, not only the id
        try (var files = Files.walk(out)) {
            assertThat(Files.readString(files.filter(f -> f.endsWith("CrearPedidoUseCase.java")).findFirst().orElseThrow()))
                    .contains("new PedidoCreadoEvent(id, command.localizador(), command.estado(), command.total())")
                    .as("on the topic the event says").containsPattern("streamBridge\\.send\\(\\s*\"ventas\\.pedidos\\.pedido-creado\"");
        }
        try (var files = Files.walk(out)) {
            var yaml = files.filter(f -> f.endsWith("application.yaml") && f.toString().contains("ventas")).map(DrawnApiGenerationTest::read).toList();
            assertThat(yaml).as("and there the projection listens").anyMatch(y -> y.contains("destination: ventas.pedidos.pedido-creado\n"));
        }

        var read = controller(out, "ventasread");
        assertThat(read).doesNotContain("@PostMapping")
                .contains("@GetMapping(\"/pedidos\")", "ListingData<", "@GetMapping(\"/pedidos/todos\")", "@GetMapping(\"/pedidos/{id}\")",
                        "@PathVariable(\"id\") String id", ".getById(id)");
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void the_contract_says_what_the_api_answers(@TempDir Path out) throws Exception {
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("cqrs", out.toString(), null, false));

        String contract;
        try (var files = Files.walk(out.resolve("docs/openapi"))) {
            contract = files.filter(Files::isRegularFile).map(DrawnApiGenerationTest::read).reduce("", String::concat);
        }
        assertThat(contract).contains("  /pedidos:\n", "  /pedidos/{id}:\n", "  /pedidos/todos:\n", "name: \"page\"", "\"404\":",
                "$ref: \"#/components/schemas/PedidosViewReadModel\"", "$ref: \"#/components/schemas/CrearPedidoCommand\"");
        assertThat(Files.readString(out.resolve("docs/catalog.md"))).contains("`GET /pedidos/todos`");
    }

    @Test
    void a_query_only_answers_to_the_roles_drawn_to_it(@TempDir Path out, @TempDir Path dir) throws Exception {
        var text = Files.readString(MODEL);
        var query = java.util.regex.Pattern.compile("targetQueryServiceId: \"([^\"]+)\"").matcher(text);
        assertThat(query.find()).isTrue();
        assertThat(text).doesNotContain("\nroles:");
        var model = Files.writeString(dir.resolve("model.yaml"), text + "\nroles:\n- {id: \"role-ventas\", name: \"Ventas\", allowedQueryServiceIds: [\"" + query.group(1) + "\"]}\n");
        try {
            repository.loadFrom(model.toString());
            generateCodeUseCase.handle(new GenerateCodeCommand("cqrs", out.toString(), null, true));
        } finally {
            repository.loadFrom(MODEL.toString());
        }

        // role names are written as escaped Java string literals ('Ventas' as \'Ventas\')
        assertThat(controller(out, "ventasread").replace("\\'", "'")).contains("PreAuthorize(\"hasAnyRole('Ventas')\")");
        assertThat(controller(out, "ventaswrite")).doesNotContain("PreAuthorize");
    }

    @Test
    void a_query_searches_text_with_an_index_that_says_the_same(@TempDir Path out) throws Exception {
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("cqrs", out.toString(), null, true));

        assertThat(controller(out, "ventasread")).contains("QueryService.searchPaginarPedidos(search).stream()");
        try (var files = Files.walk(out)) {
            var all = files.filter(Files::isRegularFile).toList();
            var sql = Files.readString(all.stream().filter(f -> f.endsWith("R__search_indexes.sql")).findFirst().orElseThrow());
            var java = Files.readString(all.stream().filter(f -> f.endsWith("PedidosViewReadModelDBQueryService.java")).findFirst().orElseThrow());
            assertThat(sql).contains("USING gin ((", "'spanish'");
            var document = sql.substring(sql.indexOf("gin ((") + 6, sql.lastIndexOf("));"));
            assertThat(java).contains("\"" + document + "\"");
        }
    }

    @Test
    void two_versions_live_side_by_side_and_the_old_one_says_when_it_goes(@TempDir Path out, @TempDir Path dir) throws Exception {
        var text = Files.readString(MODEL);
        var api = text.substring(text.indexOf("- id: \"api-pedidos\""));
        var end = java.util.regex.Pattern.compile("(?m)^(#|[a-zA-Z]+:)").matcher(api);
        if (end.find()) api = api.substring(0, end.start());
        var name = "  name: \"PedidosAPI\"\n";
        var v1 = api.replace(name, name + "  version: \"1\"\n  sunsetDate: \"2027-06-30\"\n");
        var v2 = api.replace("\"api-pedidos\"", "\"api-pedidos-2\"").replace("\"aop-", "\"aop2-").replace(name, name + "  version: \"v2\"\n");
        var model = Files.writeString(dir.resolve("model.yaml"), text.replace(api, v1 + v2));
        try {
            repository.loadFrom(model.toString());
            generateCodeUseCase.handle(new GenerateCodeCommand("cqrs", out.toString(), null, false));
        } finally {
            repository.loadFrom(MODEL.toString());
        }

        assertThat(controller(out, "ventasread", "PedidosAPIV1")).contains("@GetMapping(\"/v1/pedidos\")", "class PedidosAPIV1Controller",
                "response.setHeader(\"Sunset\", \"Wed, 30 Jun 2027 00:00:00 GMT\")");
        assertThat(controller(out, "ventasread", "PedidosAPIV2")).contains("@GetMapping(\"/v2/pedidos/{id}\")").doesNotContain("Sunset", "@Deprecated");
        // the read side lives on the events of the write side: a change to one affects it
        var catalog = new com.fasterxml.jackson.databind.ObjectMapper().readTree(out.resolve("docs/catalog.json").toFile());
        assertThat(catalog.path("dependencies")).anyMatch(d -> d.path("from").asText().equals("VentasRead") && d.path("to").asText().equals("VentasWrite")
                && d.path("kind").asText().equals("consumes") && d.path("via").asText().equals("PedidoCreado"));
        assertThat(out.resolve("docs/asyncapi/VentasRead.asyncapi.yaml")).content().contains("pedidosViewProjectionOnPedidoCreado", "pedidosViewProjectionOnPedidoConfirmado");
        // each version says its own, and what its queries answer is in the contract
        var contracts = new com.fasterxml.jackson.databind.ObjectMapper().readTree(out.resolve("docs/catalog.json").toFile()).path("contracts");
        assertThat(contracts).filteredOn(c -> c.path("name").asText().contains(" PedidosAPI v1 ")).isNotEmpty().allMatch(c -> c.path("sunset").asText().equals("2027-06-30"));
        assertThat(contracts).filteredOn(c -> c.path("name").asText().contains(" PedidosAPI v2 ")).isNotEmpty().noneMatch(c -> c.has("sunset") || c.has("state"));
        assertThat(contracts).filteredOn(c -> c.path("name").asText().contains(" PedidosAPI v2 ")).anyMatch(c -> c.path("response").size() > 1);
    }

    @Test
    void a_service_is_verified_against_the_pacts_that_name_it(@TempDir Path out, @TempDir Path dir) throws Exception {
        var pact = """
                {"consumer":{"name":"web"},"provider":{"name":"%s"},"interactions":[{"description":"all","providerStates":[{"name":"order 1 exists"}],
                 "request":{"method":"GET","path":"/pedidos/todos"},"response":{"status":200}}],"metadata":{"pactSpecification":{"version":"3.0.0"}}}
                """;
        var pacts = Files.createDirectory(dir.resolve("pacts"));
        Files.writeString(pacts.resolve("web.json"), pact.formatted("VentasRead"));
        Files.writeString(pacts.resolve("other.json"), pact.formatted("SomebodyElse"));
        generateWithPacts(out, dir, "pacts");

        var app = out.resolve("ventasread/ventasread-app");
        assertThat(app.resolve("src/test/resources/pacts/web.json")).exists();
        assertThat(app.resolve("src/test/resources/pacts/other.json")).doesNotExist();
        assertThat(Files.readString(app.resolve("pom.xml"))).contains("au.com.dius.pact.provider");
        assertThat(Files.readString(out.resolve("ventaswrite/ventaswrite-app/pom.xml"))).doesNotContain("au.com.dius");
        try (var files = Files.walk(app)) {
            var tests = files.filter(f -> f.toString().contains("/pact/")).toList();
            assertThat(tests).hasSize(2);
            assertThat(Files.readString(tests.stream().filter(f -> f.endsWith("PactProviderTest.java")).findFirst().orElseThrow()))
                    .contains("@Provider(\"VentasRead\")", "@PactFolder(\"pacts\")", "verification.verifyInteraction()")
                    .doesNotContain("IgnoreNoPactsToVerify", "verification == null", "verification != null");
            assertThat(Files.readString(tests.stream().filter(f -> f.endsWith("PactStates.java")).findFirst().orElseThrow())).contains("@State(\"order 1 exists\")");
        }
    }

    @Test
    void local_pacts_must_name_the_service_and_contain_http_calls(@TempDir Path out, @TempDir Path dir) throws Exception {
        var pacts = Files.createDirectory(dir.resolve("pacts"));
        Files.writeString(pacts.resolve("other.json"), """
                {"consumer":{"name":"web"},"provider":{"name":"Other"},"interactions":[]}""");
        assertThatThrownBy(() -> generateWithPacts(out, dir, "pacts"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("VentasRead").hasMessageContaining("no consumer pacts");

        var pact = """
                {"consumer":{"name":"web"},"provider":{"name":"VentasRead"},"interactions":[%s]}""";
        var call = """
                {"request":{"method":"GET","path":"/orders"},"response":{"status":200}}""";
        Files.writeString(pacts.resolve("a.json"), pact.formatted(call));
        var another = pacts.resolve("b.json");
        Files.writeString(another, pact.formatted(""));
        assertThatThrownBy(() -> generateWithPacts(out, dir, "pacts"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("b.json").hasMessageContaining("at least one HTTP interaction");
        assertThat(out.resolve("ventasread/ventasread-app/src/test/resources/pacts/a.json")).doesNotExist();

        Files.writeString(another, pact.formatted(call + ",{}"));
        assertThatThrownBy(() -> generateWithPacts(out, dir, "pacts"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("b.json, interaction 2");
    }

    @Test
    void pacts_of_messages_live_next_to_the_http_ones_and_never_replace_them(@TempDir Path out, @TempDir Path dir) throws Exception {
        var pacts = Files.createDirectory(dir.resolve("pacts"));
        Files.writeString(pacts.resolve("v3.json"), """
                {"consumer":{"name":"mailer"},"provider":{"name":"VentasRead"},"messages":[{"description":"an order","contents":{"id":1}}]}""");
        Files.writeString(pacts.resolve("v4.json"), """
                {"consumer":{"name":"mailer"},"provider":{"name":"VentasRead"},"interactions":[{"type":"Asynchronous/Messages","description":"an order"}]}""");
        assertThatThrownBy(() -> generateWithPacts(out, dir, "pacts"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no consumer pacts");

        Files.writeString(pacts.resolve("web.json"), """
                {"consumer":{"name":"web"},"provider":{"name":"VentasRead"},"interactions":[{"type":"Synchronous/HTTP",
                 "request":{"method":"GET","path":"/orders"},"response":{"status":200}}]}""");
        generateWithPacts(out, dir, "pacts");
        try (var copied = Files.list(out.resolve("ventasread/ventasread-app/src/test/resources/pacts"))) {
            assertThat(copied.map(f -> f.getFileName().toString())).containsExactly("web.json");
        }
    }

    @Test
    void a_broker_can_still_start_without_any_pacts(@TempDir Path out, @TempDir Path dir) throws Exception {
        generateWithPacts(out, dir, "https://broker.example");
        try (var files = Files.walk(out.resolve("ventasread/ventasread-app"))) {
            var provider = files.filter(f -> f.endsWith("PactProviderTest.java")).findFirst().orElseThrow();
            assertThat(Files.readString(provider)).contains("@PactBroker(", "@IgnoreNoPactsToVerify", "verification != null")
                    .doesNotContain("@PactFolder(");
        }
    }

    private void generateWithPacts(Path out, Path dir, String from) throws Exception {
        var name = "  name: \"VentasRead\"\n  moduleIds:";
        var model = Files.writeString(dir.resolve("model.yaml"), Files.readString(MODEL).replace(name, name.replace("  moduleIds:", "  consumerPactsFrom: \"" + from + "\"\n  moduleIds:")));
        try {
            repository.loadFrom(model.toString());
            generateCodeUseCase.handle(new GenerateCodeCommand("cqrs", out.toString(), null, true));
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    private static String controller(Path out, String context) throws Exception {
        return controller(out, context, "PedidosAPI");
    }

    private static String controller(Path out, String context, String api) throws Exception {
        try (var files = Files.walk(out)) {
            var file = files.filter(f -> f.endsWith("infra/in/rest/" + api + "Controller.java") && f.toString().contains("/" + context + "/"))
                    .findFirst().orElseThrow(() -> new AssertionError("no controller in " + context));
            return Files.readString(file);
        }
    }
}
