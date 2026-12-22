package io.mateu.modux.modeldrivengenerator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ScenarioRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BddScenarioEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseScenarioEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** A scenario of the model is a red test in the custom zone, once; then it is the developer's. */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class ScenarioTestsGenerationTest {

    private static final Path MODEL = Path.of("src", "test", "resources", "examples", "hello-mapping-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void a_scenario_is_a_red_test_once_and_the_developers_from_then_on(@TempDir Path tmp, CapturedOutput log) throws Exception {
        var model = tmp.resolve("store.yaml");
        Files.copy(MODEL, model);
        repository.loadFrom(model.toAbsolutePath().toString());
        say("Con Ana, responde \"¡Hola, Ana!\" */ \\u002a");
        var context = repository.findAllOfType(BoundedContextEntity.class).getFirst();
        repository.save(context.toBuilder().bddScenarios(List.of(
                new BddScenarioEntity("whole", "f", "Todo junto", null, "Given nada\nWhen saludo\nThen hay saludo", null))).build());

        var output = tmp.resolve("out");
        generate(output);
        var tests = tests(output);
        assertThat(tests).hasSize(2);
        var test = tests.stream().filter(t -> t.toString().contains("ConNombre")).findFirst().orElseThrow();
        var java = Files.readString(test);
        assertThat(java).contains("/s1\n", "is not implemented yet", "responde \\\"¡Hola, Ana!\\\"")
                // the text cannot end the comment nor write an escape the compiler would read
                .contains("* / \\ u002a");
        assertThat(tests).anySatisfy(t -> assertThat(Files.readString(t)).contains("* When saludo"));

        // renamed and written by the developer: found by its mark, not touched, not repeated
        var mine = test.resolveSibling("Mine.java");
        Files.writeString(mine, java.replaceAll("fail\\(", "ok("));
        Files.delete(test);
        generate(output);
        assertThat(tests(output)).hasSize(2).contains(mine);
        assertThat(Files.readString(mine)).contains("ok(");
        assertThat(log.getOut()).doesNotContain("says something else now");

        say("Con Luis, responde otra cosa");
        generate(output);
        assertThat(log.getOut()).contains("says something else now").contains("Mine.java");
        assertThat(Files.readString(mine)).contains("Ana");
    }

    @Test
    void a_scenario_needs_an_id_of_its_own_and_to_say_what_happens() {
        var useCase = UseCaseEntity.builder().id("uc").name("Greet").scenarios(List.of(
                new UseCaseScenarioEntity("a", "One", "x"), new UseCaseScenarioEntity("a", "Two", "y"),
                new UseCaseScenarioEntity("b", "Three", " "))).build();
        assertThat(ScenarioRules.check(List.of(useCase))).extracting("message")
                .satisfiesExactly(m -> assertThat((String) m).contains("Two", "id of its own"),
                        m -> assertThat((String) m).contains("Three", "does not say"));
    }

    private void say(String text) {
        var useCase = repository.findAllOfType(UseCaseEntity.class).getFirst();
        repository.save(useCase.toBuilder().scenarios(List.of(new UseCaseScenarioEntity("s1", "Con nombre", text))).build());
    }

    private void generate(Path output) {
        generateCode.handle(new GenerateCodeCommand("hola", output.toString(), null, false));
    }

    private static List<Path> tests(Path output) throws Exception {
        try (var walk = Files.walk(output)) {
            return walk.filter(p -> p.toString().contains("-custom/src/test/java") && p.toString().endsWith(".java")).toList();
        }
    }
}
