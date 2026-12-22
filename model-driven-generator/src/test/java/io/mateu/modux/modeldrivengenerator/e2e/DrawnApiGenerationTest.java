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

        // the event of a creation carries what its model says, not only the id
        try (var files = Files.walk(out)) {
            assertThat(Files.readString(files.filter(f -> f.endsWith("CrearPedidoUseCase.java")).findFirst().orElseThrow()))
                    .contains("new PedidoCreadoEvent(id, command.localizador(), command.estado(), command.total())");
        }

        var read = controller(out, "ventasread");
        assertThat(read).doesNotContain("@PostMapping")
                .contains("@GetMapping(\"/pedidos\")", "ListingData<", "@GetMapping(\"/pedidos/todos\")", "@GetMapping(\"/pedidos/{id}\")",
                        "@PathVariable(\"id\") String id", ".getById(id)");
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
            generateCodeUseCase.handle(new GenerateCodeCommand("cqrs", out.toString(), null, true));
        } finally {
            repository.loadFrom(MODEL.toString());
        }

        assertThat(controller(out, "ventasread", "PedidosAPIV1")).contains("@GetMapping(\"/v1/pedidos\")", "class PedidosAPIV1Controller",
                "response.setHeader(\"Sunset\", \"Wed, 30 Jun 2027 00:00:00 GMT\")");
        assertThat(controller(out, "ventasread", "PedidosAPIV2")).contains("@GetMapping(\"/v2/pedidos/{id}\")").doesNotContain("Sunset");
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
