package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import javax.tools.ToolProvider;
import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The system's own work (jobs, subscriptions, the engine, an agent calling a read) is no exception to
 * a read restriction: it sees the names of restricted rows only where SYSTEM is granted the query —
 * an agent's grant. Runs the generated RowNames (against a stand-in for the generated Forbidden that
 * answers for a given set of roles) and reads the roles the generated list passes it.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RowNamesForTheSystemTest {

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @AfterAll
    void restore() {
        repository.loadFrom(HighLevelPatternsTest.STORE.toString());
    }

    static final String BOOKING = """
            - id: "model-booking"
              name: "Booking"
              fields:
              - {id: "f-b-tariff", name: "tariff", basicType: true, type: "integer", referenceAggregateId: "agg-tariff"}
            """;

    private Path generate(Path dir, boolean agentGranted) throws Exception {
        var model = Files.readString(Path.of("src/test/resources/stores/money.yaml"))
                .replace("aggregateIds: [\"agg-tariff\"]", "aggregateIds: [\"agg-tariff\", \"agg-booking\"]")
                .replace("- {id: \"agg-tariff\", name: \"Tariff\", modelId: \"model-tariff\"}",
                        "- {id: \"agg-tariff\", name: \"Tariff\", modelId: \"model-tariff\"}\n"
                                + "- {id: \"agg-booking\", name: \"Booking\", modelId: \"model-booking\"}")
                .replace("models:\n", "models:\n" + BOOKING)
                + """

                queryServices:
                - {id: "qs-tariffs", name: "Tariffs", boundedContextId: "bc-fleet", operations: [{id: "q-list", name: "list", outputModelId: "model-tariff", cardinality: "List"}]}
                roles:
                - {id: "role-jefe", name: "Jefe de ventas", allowedQueryServiceIds: ["qs-tariffs"]}
                """
                + (agentGranted ? """
                aiAgents:
                - {id: "agente", name: "Agente", description: "lee tarifas", allowedQueryServiceIds: ["qs-tariffs"]}
                """ : "");
        var file = dir.resolve(agentGranted ? "agent.yaml" : "plain.yaml");
        Files.writeString(file, model);
        repository.loadFrom(file.toString());
        var out = dir.resolve(agentGranted ? "agent" : "plain");
        generateCodeUseCase.handle(new GenerateCodeCommand("rental", out.toString(), null, false));
        return out;
    }

    private static String file(Path out, String name) throws Exception {
        try (Stream<Path> files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.getFileName().toString().equals(name)).findFirst().orElseThrow());
        }
    }

    /** The generated RowNames, compiled with a Forbidden that grants exactly these roles. */
    private static Method nameOf(Path work, String rowNames, Set<String> callerRoles) throws Exception {
        var pkg = rowNames.substring(rowNames.indexOf("package ") + 8, rowNames.indexOf(';'));
        var src = Files.createDirectories(work.resolve("src"));
        Files.writeString(src.resolve("RowNames.java"), rowNames);
        Files.writeString(src.resolve("Forbidden.java"), "package " + pkg + ";\n"
                + "public final class Forbidden {\n"
                + "  static java.util.Set<String> caller = java.util.Set.of(" + String.join(",", callerRoles.stream().map(r -> "\"" + r + "\"").toList()) + ");\n"
                + "  public static boolean allows(String... roles) { return java.util.Arrays.stream(roles).anyMatch(caller::contains); }\n"
                + "}\n");
        var classes = Files.createDirectories(work.resolve("classes"));
        var ok = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", classes.toString(),
                src.resolve("RowNames.java").toString(), src.resolve("Forbidden.java").toString());
        assertThat(ok).as("RowNames compiles").isZero();
        var loader = new URLClassLoader(new java.net.URL[]{classes.toUri().toURL()}, RowNamesForTheSystemTest.class.getClassLoader());
        return loader.loadClass(pkg + ".RowNames").getMethod("nameOf", Object.class, Function.class, String[].class);
    }

    private static Object name(Method nameOf, String... rowRoles) throws Exception {
        Function<String, Object> lookup = id -> "TARIFA-SECRETA";
        return nameOf.invoke(null, "7", lookup, rowRoles);
    }

    @Test
    void the_system_without_a_grant_sees_the_id(@TempDir Path dir) throws Exception {
        var out = generate(dir, false);
        var list = file(out, "BookingDBQueryService.java").replaceAll("\\s+", " ");
        // the booking's list passes the tariff rows' roles: SYSTEM is not among them
        assertThat(list).containsPattern("label\\(tariffLabels, [^;]*, \"Jefe de ventas\"\\)").doesNotContain("\"SYSTEM\"");
        var nameOf = nameOf(dir.resolve("run-system"), file(out, "RowNames.java"), Set.of("SYSTEM", "SISTEMA"));
        assertThat(name(nameOf, "Jefe de ventas")).isEqualTo("7");
        // and the role itself still sees the name (so the check cannot pass by showing nothing)
        var jefe = nameOf(dir.resolve("run-jefe"), file(out, "RowNames.java"), Set.of("Jefe de ventas"));
        assertThat(name(jefe, "Jefe de ventas")).isEqualTo("TARIFA-SECRETA");
    }

    @Test
    void the_system_with_an_agents_grant_sees_the_name(@TempDir Path dir) throws Exception {
        var out = generate(dir, true);
        var list = file(out, "BookingDBQueryService.java").replaceAll("\\s+", " ");
        assertThat(list).containsPattern("label\\(tariffLabels, [^;]*, \"Jefe de ventas\", \"SYSTEM\"\\)");
        var nameOf = nameOf(dir.resolve("run-system"), file(out, "RowNames.java"), Set.of("SYSTEM", "SISTEMA"));
        assertThat(name(nameOf, "Jefe de ventas", "SYSTEM")).isEqualTo("TARIFA-SECRETA");
    }
}
