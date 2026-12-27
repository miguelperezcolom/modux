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
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScenarioFactEntity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ScenarioElements;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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

    @Test
    void a_scenario_that_names_elements_reads_as_given_when_then() {
        var useCase = pay(new UseCaseScenarioEntity("s", "Paid", "The usual one.",
                List.of(new ScenarioFactEntity(null, "order", null, Map.of("status", "OPEN"))), Map.of("orderId", "7"),
                List.of(new ScenarioFactEntity("paid", null, null, Map.of("total", "10.00"))), Map.of("ok", "true"), null));
        assertThat(new ScenarioElements(shop(useCase)).text(useCase, useCase.scenarios().getFirst())).isEqualTo("""
                The usual one.
                Given Order: status = OPEN
                When Pay: orderId = 7
                Then Paid has happened: total = 10.00
                Then it answers: ok = true""");
        assertThat(ScenarioRules.check(shop(useCase))).isEmpty();

        var refused = pay(new UseCaseScenarioEntity("s", "Twice", null, null, null,
                List.of(new ScenarioFactEntity(null, null, "once", null)), null, null));
        assertThat(new ScenarioElements(shop(refused)).text(refused, refused.scenarios().getFirst()))
                .isEqualTo("When Pay\nThen it is refused by the rule Paid only once");
        assertThat(ScenarioRules.check(shop(refused))).isEmpty();
    }

    @Test
    void what_a_scenario_says_has_to_be_true_of_the_model() {
        var useCase = pay(new UseCaseScenarioEntity("s", "Paid", null,
                List.of(new ScenarioFactEntity(null, "order", null, Map.of("status", "GONE")), new ScenarioFactEntity(null, null, "once", null)),
                Map.of("order", "7"),
                List.of(new ScenarioFactEntity("paid", null, null, Map.of("amount", "10.00")), new ScenarioFactEntity("paid", "order", null, null)), null, null));
        assertThat(ScenarioRules.check(shop(useCase))).extracting("message").satisfiesExactlyInAnyOrder(
                m -> assertThat((String) m).contains("'order'", "receives does not have"),
                m -> assertThat((String) m).contains("rule in 'given'"),
                m -> assertThat((String) m).contains("'status' of Order is 'GONE'"),
                m -> assertThat((String) m).contains("'amount', which Paid does not have"),
                m -> assertThat((String) m).contains("exactly one thing"));
    }

    private static UseCaseEntity pay(UseCaseScenarioEntity scenario) {
        return UseCaseEntity.builder().id("pay").name("Pay").inputModelId("in").outputModelId("out").scenarios(List.of(scenario)).build();
    }

    private List<Object> shop(UseCaseEntity useCase) {
        try {
            var yaml = Files.writeString(Files.createTempDirectory("scenarios").resolve("store.yaml"), """
                    models:
                    - {id: in, name: PayCommand, fields: [{id: a, name: orderId, basicType: true, type: string}]}
                    - {id: out, name: PayResult, fields: [{id: b, name: ok, basicType: true, type: bool}]}
                    - {id: m-paid, name: PaidPayload, fields: [{id: c, name: total, basicType: true, type: money}]}
                    - {id: m-order, name: OrderModel, fields: [{id: d, name: status, isEnum: true, enumId: st}]}
                    enums:
                    - {id: st, name: Status, values: [{id: o, name: OPEN}, {id: p, name: PAID}]}
                    aggregates:
                    - {id: order, name: Order, modelId: m-order, invariants: [{id: once, name: Paid only once}]}
                    domainEvents:
                    - {id: paid, name: Paid, modelId: m-paid}
                    """);
            repository.loadFrom(yaml.toString());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        var elements = new java.util.ArrayList<Object>(repository.allElements());
        elements.add(useCase);
        return elements;
    }

    /** What the editor writes is what the generator reads, and it reaches the test. */
    @Test
    void a_scenario_read_from_the_files_becomes_its_test(@TempDir Path tmp) throws Exception {
        var model = tmp.resolve("store.yaml");
        var yaml = Files.readString(MODEL);
        Files.writeString(model, yaml);
        repository.loadFrom(model.toAbsolutePath().toString());
        var useCase = repository.findAllOfType(UseCaseEntity.class).getFirst();
        repository.save(useCase.toBuilder().scenarios(List.of(new UseCaseScenarioEntity("s1", "Con nombre", null, null,
                Map.of("nombre", "Ana"), null, Map.of("saludo", "Hola, Ana"), null))).build());
        repository.loadFrom(model.toAbsolutePath().toString());
        generate(tmp.resolve("out"));
        assertThat(tests(tmp.resolve("out"))).singleElement().satisfies(t -> assertThat(Files.readString(t))
                .contains(" * When " + useCase.name() + ": nombre = Ana\n * Then it answers: saludo = Hola, Ana\n"));
    }

    @Test
    void a_complete_example_runs_the_real_mapper_and_follows_the_model(@TempDir Path tmp) throws Exception {
        var model = tmp.resolve("store.yaml");
        Files.copy(MODEL, model);
        repository.loadFrom(model.toString());
        var useCase = repository.findAllOfType(UseCaseEntity.class).getFirst();
        var output = tmp.resolve("out");
        for (var name : List.of("Ana", "Pat")) {
            var scenario = new UseCaseScenarioEntity("answer", "Greeting", null, null,
                    Map.of("nombre", name), null, Map.of("mensaje", "¡Hola, " + name + "!"), null);
            repository.save(useCase.toBuilder().scenarios(List.of(scenario)).build());
            generate(output);
            assertThat(tests(output)).isEmpty();
            try (var files = Files.walk(output)) {
                var test = files.filter(p -> p.endsWith("SaludarExample1Test.java")).findFirst().orElseThrow();
                assertThat(Files.readString(test)).contains("modux-scenario:uc-saludar/answer", "SaludarASaludoMapper()",
                        "useCase.handle(command)", "result.mensaje()", "¡Hola, " + name + "!").doesNotContain("Mockito");
            }
        }
        // A renamed test takes precedence even after the example becomes executable.
        var mine = output.resolve("hola/hola-custom/src/test/java/Mine.java");
        Files.createDirectories(mine.getParent());
        Files.writeString(mine, "// modux-scenario:uc-saludar/answer\n");
        generate(output);
        assertThat(Files.readString(mine)).isEqualTo("// modux-scenario:uc-saludar/answer\n");
        try (var files = Files.walk(output)) {
            assertThat(files.noneMatch(p -> p.endsWith("SaludarExample1Test.java"))).isTrue();
        }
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
