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

    private static String controller(Path out, String context) throws Exception {
        try (var files = Files.walk(out)) {
            var file = files.filter(f -> f.endsWith("infra/in/rest/PedidosAPIController.java") && f.toString().contains("/" + context + "/"))
                    .findFirst().orElseThrow(() -> new AssertionError("no controller in " + context));
            return Files.readString(file);
        }
    }
}
