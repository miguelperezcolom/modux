package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What the catalogue says a service offers over REST is there: a create of an aggregate as much as any other use case. */
@SpringBootTest
class EveryOfferedApiAnswersTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @ParameterizedTest
    @ValueSource(strings = {"cqrs", "saga", "event-driven"})
    void everyUseCaseOfTheCatalogueHasItsController(String sample, @TempDir Path tmp) throws Exception {
        var model = Files.copy(Path.of("../sample/patterns", sample, "model-driven-store.yaml"), tmp.resolve("store.yaml"));
        repository.loadFrom(model.toString());
        var project = repository.findAllOfType(ProjectEntity.class).getFirst().id();
        var crud = repository.findById("uc-crearPedido", UseCaseEntity.class);
        // there it is the create of its aggregate; in the others, a use case like any other
        var isCrud = sample.equals("cqrs");
        if (isCrud) crud.ifPresent(uc -> repository.save(uc.toBuilder().allowedRoles(List.of("Ventas")).build()));
        var out = tmp.resolve("out");
        generateCode.handle(new GenerateCodeCommand(project, out.toString(), null, false));

        var apis = new ObjectMapper().readTree(out.resolve("docs/catalog.json").toFile()).path("apis");
        // an API somebody drew has no version, and its own controller (DrawnApiGenerationTest)
        assertThat(apis).isNotEmpty().filteredOn(api -> !api.path("version").asText().isEmpty()).isNotEmpty().allSatisfy(api ->
                assertThat(source(out, "@RequestMapping(\"" + api.path("path").asText() + "\")")).as(api.toString()).hasSize(1));
        // and asks for the same role as the screens
        if (isCrud) assertThat(source(out, "class CreatePedidoUseCase ").getFirst()).containsPattern("hasAnyRole\\(\\W*Ventas\\W*\\)");
    }

    private static List<String> source(Path out, String holding) throws IOException {
        try (var files = Files.walk(out)) {
            return files.filter(f -> f.toString().endsWith(".java")).map(f -> {
                try { return Files.readString(f); } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
            }).filter(s -> s.contains(holding)).toList();
        }
    }
}
