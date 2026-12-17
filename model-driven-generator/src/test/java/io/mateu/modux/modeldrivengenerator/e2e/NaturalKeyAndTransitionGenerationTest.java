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
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two gaps the CRS–Opera–Salesforce cycle's cancellation uncovered (ipaas-idp-plan.md, 3.3 G and H):
 * a use case whose command carries an aggregate's natural key (a locator), not its id, loads it by
 * that key; and an operation that is only a lifecycle transition is the aggregate's own method, with
 * no operation class and no hook. The use case's result comes from the loaded aggregate.
 */
@SpringBootTest
class NaturalKeyAndTransitionGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/natural-key-transition.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void loadsByTheNaturalKeyAndRunsThePureTransitionWithNoHook(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());

        generateCode.handle(new GenerateCodeCommand("estancias", output.toString(), null, false));

        var useCase = read(output, "AnularEstanciaUseCase.java").replaceAll("\\s+", " ").replace("( ", "(");
        assertThat(useCase).contains(
                "estanciaRepository .findByLocalizador(command.localizador())",
                "estancia.anular();",
                "estanciaRepository.save(estancia);",
                "new AnularEstanciaResult(estancia.getLocalizador(), estancia.getHotelCodigo(), estancia.getOperaId())");
        assertThat(useCase).doesNotContain("steps.", "TODO", "AnularEstanciaOperation");

        assertThat(read(output, "EstanciaRepository.java")).contains("Optional<Estancia> findByLocalizador(String localizador)");
        assertThat(read(output, "EstanciaEntityRepository.java")).contains("findFirstByLocalizador(String localizador)");
        assertThat(read(output, "EstanciaDBRepository.java")).contains("repository.findFirstByLocalizador(localizador).map(this::toDomain)");

        var aggregate = read(output, "Estancia.java").replaceAll("\\s+", " ");
        assertThat(aggregate).contains("public void anular() {", "case \"Activa\" -> this.estado = \"Anulada\";");

        try (Stream<Path> walk = Files.walk(output)) {
            var names = walk.map(p -> p.getFileName().toString()).toList();
            assertThat(names).doesNotContain("AnularEstanciaOperation.java", "DefaultAnularEstanciaOperation.java",
                    "AnularEstanciaSteps.java");
        }
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().contains("/src/main/"))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
