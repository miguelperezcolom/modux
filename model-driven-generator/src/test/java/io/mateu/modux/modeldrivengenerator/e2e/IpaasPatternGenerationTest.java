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
 * The iPaaS pattern ({@code sample/patterns/ipaas}) generates with no hook: a new aggregate is born
 * from what the use case has at hand, and the domain event its CREATE operation registers goes out
 * after the save (DEC-02). Its {@code e2e.sh} runs the result; this pins the generated code.
 */
@SpringBootTest
class IpaasPatternGenerationTest {

    private static final Path MODEL = Path.of("../sample/patterns/ipaas/model-driven-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().contains("/src/main/"))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }

    @Test
    void aNewAggregateIsBornFromThePipelineAndItsEventGoesOutAfterTheSave(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        // a copy: loading a store refreshes the schema next to it, and the sample must stay as it is
        repository.loadFrom(SampleModels.copyOf(MODEL, tmp).toString());

        generateCode.handle(new GenerateCodeCommand("ipaas-reservas", output.toString(), null, false));

        var useCase = read(output, "ConfirmarReservaUseCase.java");
        // one entry per statement: the generated code is formatted, long calls wrap
        var lines = java.util.Arrays.stream(useCase.replaceAll("\\s*\\n\\s*", " ").split(";"))
                .map(String::strip).toList();
        int call = indexOf(lines, "var bloquearHabitacion = bloquearHabitacionClient.call(");
        int born = indexOf(lines, "var reserva = Reserva.of(");
        int saved = indexOf(lines, "var reservaId = reservaRepository.save(reserva)");
        int published = indexOf(lines, "reservaConfirmadaPublisher.publish(");
        int result = indexOf(lines, "result = new ConfirmarReservaResult(");

        // born from the command and what the hotel ACL answered, then saved, then the event
        assertThat(lines.get(born)).contains("command.localizador()", "bloquearHabitacion.codigoBloqueo()");
        assertThat(call).isLessThan(born);
        assertThat(born).isLessThan(saved);
        assertThat(saved).isLessThan(published);
        // the saved id is at hand for the event and the result
        assertThat(lines.get(published)).contains("String.valueOf(reservaId.value())");
        assertThat(lines.get(result)).contains("String.valueOf(reservaId.value())", "reserva.getCodigoBloqueo()");
        assertThat(published).isLessThan(result);
        // no hook: nothing left for the custom zone
        assertThat(useCase).doesNotContain("steps.", "TODO");
        try (Stream<Path> walk = Files.walk(output)) {
            assertThat(walk.anyMatch(p -> p.getFileName().toString().equals("ConfirmarReservaSteps.java"))).isFalse();
        }
    }

    private static int indexOf(java.util.List<String> lines, String prefix) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).contains(prefix)) return i;
        }
        throw new AssertionError("no statement contains: " + prefix);
    }
}
