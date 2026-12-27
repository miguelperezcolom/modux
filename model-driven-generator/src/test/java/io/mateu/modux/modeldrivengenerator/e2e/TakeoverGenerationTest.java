package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ArrivalRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What an old system keeps, copied here until it is taken over: {@code sample/patterns/relevo}. */
@SpringBootTest
class TakeoverGenerationTest {

    static final Path MODEL = Path.of("../sample/patterns/relevo/model-driven-store.yaml").toAbsolutePath().normalize();

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;
    @Autowired
    CommonFileRepository repository;

    @Test
    void only_what_is_taken_from_there_is_copied(@TempDir Path out) throws Exception {
        generate(out, MODEL);
        assertThat(file(out, "ClienteCopy.java")).contains(
                "Payloads.text(Payloads.get(said,\"codigo\"))",
                "TakeoverRegister.oneOf(\"tipo\",Payloads.text(Payloads.get(said,\"tipo\")),java.util.List.of(\"VIP\",\"NORMAL\"))",
                // nobody there fills it
                "before==null?null:before.getNotas()",
                // that it is not the same is told, not what it says
                "compare(\"telefono\",theirs.getTelefono(),ours.getTelefono(),true",
                "Payloads.holds(\"codCli!=\\'PRUEBA\\'\",row)");
        // born where the lifecycle says when nobody says otherwise, and in no state it does not have
        assertThat(file(out, "PedidoCopy.java")).contains("TakeoverRegister.oneOf(\"estado\"", "java.util.List.of(\"ABIERTO\",\"SERVIDO\")");
    }

    @Test
    void what_it_points_to_is_waited_for(@TempDir Path out) throws Exception {
        generate(out, MODEL);
        var copy = file(out, "PedidoCopy.java");
        assertThat(copy).contains("takeover.waits(NAME,saved.getId(),\"cliente\",\"Cliente\"");
        // the customer may be arriving at that very moment: it ends, and it is looked for again
        assertThat(copy.substring(copy.indexOf("privateLongclienteCalled"))).containsSubsequence("findFirstByCodigo", "takeover.finish(\"Cliente\")", "findFirstByCodigo");
    }

    @Test
    void nobody_changes_it_here_until_it_is_turned(@TempDir Path out) throws Exception {
        generate(out, MODEL);
        for (var name : List.of("Cliente", "Pedido")) {
            var repository = file(out, name + "DBRepository.java");
            for (var method : List.of("save(", "deleteAllById(")) {
                assertThat(repository.substring(repository.indexOf(method)).replaceFirst("^[^{]*\\{", "")).startsWith("takeover.mustBeHere(\"" + name + "\",\"ERP\")");
            }
        }
        var subscription = file(out, "ClientesDelErpSubscription.java");
        // what was there the first time, and what is deleted, matter too
        assertThat(subscription).contains("takeover.copy(\"Cliente\").told(Payloads.change(payload,null,null))").doesNotContain("change.existing()", "change.deleted()");
        assertThat(Files.readString(out.resolve("docker-compose.yml"))).contains("ERP_JDBC_URL", "ERP_JDBC_PASSWORD");
        try (var files = Files.walk(out)) {
            assertThat(files.filter(f -> f.toString().endsWith(".sql")).map(TakeoverGenerationTest::read)).anyMatch(sql -> sql.contains("modux_takeover_waiting"));
        }
    }

    @Test
    void the_model_is_right(@TempDir Path dir) throws Exception {
        assertThat(findings(read(MODEL), dir)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "uniqueKeys: [[codigo]] | uniqueKeys: [] | needs a unique key",
            "aggregateId: \"cliente\", modelMappingId | aggregateId: \"nadie\", modelMappingId | which aggregate of its context",
            "aggregateId: \"pedido\", modelMappingId | aggregateId: \"cliente\", modelMappingId | taken over twice",
            "sourceFieldId: \"rc-cod\", targetFieldId: \"c-cod\" | sourceFieldId: \"rc-cod\", targetFieldId: \"c-not\" | Nothing that comes says the 'codigo'",
            "externalSystems: | roles: [{id: jefe, name: JEFE}]¶externalSystems: | does not say who decides"})
    void what_is_missing_is_said(String from, String to, String expected, @TempDir Path dir) throws Exception {
        var text = read(MODEL);
        assertThat(text).contains(from);
        assertThat(findings(text.replaceFirst(java.util.regex.Pattern.quote(from), java.util.regex.Matcher.quoteReplacement(to.replace("¶", "\n"))), dir))
                .extracting(LintFinding::message).anyMatch(m -> m.contains(expected));
    }

    /** One of the customers can be created here too, when it is their turn: its type is one of a few. */
    @Test
    void a_field_of_an_enumeration_is_filled_from_the_command(@TempDir Path out) throws Exception {
        var text = read(MODEL).replace("useCaseIds: [\"uc-alta\"]", "useCaseIds: [\"uc-alta\", \"uc-cliente\"]").replace("modelMappings:\n", """
                - id: "uc-cliente"
                  name: "AltaDeCliente"
                  inputModelId: "model-cliente"
                  steps:
                  - {id: "s-cli", name: "Guardar", type: "SaveAggregate", aggregateId: "cliente"}
                modelMappings:
                """);
        generate(out.resolve("out"), Files.writeString(out.resolve("model.yaml"), text));
        assertThat(file(out, "AltaDeClienteUseCase.java")).contains("Cliente.of(command.codigo(),command.nombre(),",
                ".BusinessRuleException.oneOf(com.ejemplos.relevo.tienda.domain.aggregates.cliente.vo.Tipo.class,\"tipo\",command.tipo())").doesNotContain("steps.");
        assertThat(file(out, "BusinessRuleException.java")).contains("oneOf(Class<E>type,Stringfield,Objectvalue)", "throwinvalid(");
    }

    @Test
    void without_a_key_nothing_is_generated(@TempDir Path out) throws Exception {
        var model = Files.writeString(out.resolve("model.yaml"), read(MODEL).replace("uniqueKeys: [[codigo]]", "uniqueKeys: []"));
        assertThatThrownBy(() -> generate(out.resolve("out"), model)).hasStackTraceContaining("it needs a unique key");
    }

    private List<LintFinding> findings(String text, Path dir) throws Exception {
        repository.loadFrom(Files.writeString(dir.resolve("model.yaml"), text).toString());
        try {
            return ArrivalRules.check(repository.allElements());
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    private void generate(Path out, Path model) {
        repository.loadFrom(model.toString());
        try {
            generateCodeUseCase.handle(new GenerateCodeCommand("relevo", out.toString(), null, false));
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    /** Without its spaces: how it is laid out depends on where it is generated. */
    private static String file(Path out, String name) throws Exception {
        try (var files = Files.walk(out)) {
            return read(files.filter(f -> f.getFileName().toString().equals(name)).findFirst().orElseThrow()).replaceAll("\\s+", "");
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
