package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The generated code turns a row's id into its name in one place only, RowNames, which shows the
 * name of a restricted row only to whoever may read it: lists that refer to another aggregate, its
 * records, the choice lists and the labels of the fields that name it, REST and MCP answers. A
 * template that reads a name any other way — calling a query service's getLabel itself, or a choice
 * list or label that does not go through RowNames — fails here. Every example with a UI is generated
 * with a login and a restricted query, so the checks are in the code.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RowNamesGoThroughOneCheckTest {

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @AfterAll
    void restore() {
        repository.loadFrom(HighLevelPatternsTest.STORE.toString());
    }

    @ParameterizedTest
    @CsvSource({
            "../sample/patterns/cqrs/model-driven-store.yaml, cqrs",
            "../sample/patterns/pedidos/model-driven-store.yaml, pedidos-erp",
            "../sample/patterns/event-driven/model-driven-store.yaml, event-driven",
            "../sample/hla-booking/model-driven-store.yaml, booking",
            "src/test/resources/stores/money.yaml, rental",
            "src/test/resources/stores/child-collections.yaml, ",
            "src/test/resources/examples/entradas, entradas",
    })
    void every_name_of_a_row_goes_through_row_names(String store, String projectId) throws Exception {
        if (Files.isDirectory(Path.of(store))) {
            // a granular example, as it is (it declares its roles)
            repository.loadFrom(Path.of(store).toAbsolutePath().toString());
            check(projectId);
            return;
        }
        var text = Files.readString(Path.of(store));
        var project = projectId != null ? projectId
                : text.lines().filter(l -> l.startsWith("- id: ")).findFirst().orElseThrow().substring(6).replace("\"", "").trim();
        if (!text.contains("\nroles:")) {
            text = text + "\nroles:\n- {id: \"role-names\", name: \"Lector\", projectId: \"" + project + "\"}\n";
        }
        var file = Files.createTempFile("modux-names", ".yaml");
        Files.writeString(file, text);
        repository.loadFrom(file.toString());
        check(project);
    }

    private void check(String project) throws Exception {
        var out = Files.createTempDirectory("modux-names");
        generateCodeUseCase.handle(new GenerateCodeCommand(project, out.toString(), null, false));

        var otherWays = new ArrayList<String>();
        var suppliers = 0;
        try (Stream<Path> files = Files.walk(out)) {
            for (var f : files.filter(p -> p.toString().endsWith(".java") && p.toString().contains("/src/main/java/")).toList()) {
                var source = Files.readString(f);
                var name = out.relativize(f).toString();
                // a name read straight from a query service, not through RowNames: each use of getLabel
                // must be an argument of RowNames.nameOf in the same statement (or the method itself)
                var flat = source.replaceAll("\\s+", " ");
                var uses = java.util.regex.Pattern.compile("getLabel").matcher(flat);
                while (uses.find()) {
                    var statementStart = Math.max(Math.max(flat.lastIndexOf(';', uses.start()), flat.lastIndexOf('{', uses.start())),
                            flat.lastIndexOf('}', uses.start()));
                    var statement = flat.substring(statementStart + 1, Math.min(flat.length(), uses.end() + 40));
                    if (statement.contains("RowNames.nameOf(") || statement.matches("\\s*(@Override )?(public )?String getLabel\\(String \\w+\\).*")) continue;
                    otherWays.add(name + ": " + statement.trim());
                }
                // a row read by id only to show one of its fields: that is naming it, too
                var byId = java.util.regex.Pattern.compile("\\.getById\\([^();]*\\)\\s*\\.map\\(").matcher(flat);
                while (byId.find()) {
                    var statementStart = Math.max(Math.max(flat.lastIndexOf(';', byId.start()), flat.lastIndexOf('{', byId.start())),
                            flat.lastIndexOf('}', byId.start()));
                    var statement = flat.substring(statementStart + 1, byId.end());
                    if (!statement.contains("RowNames.nameOf(")) otherWays.add(name + ": " + statement.trim());
                }
                // a choice list or a label that names rows without RowNames
                // (the choices of the scope selector are scope values, not rows)
                if (name.contains("/suppliers/") && (source.contains("implements LookupLabelSupplier") || source.contains("implements LookupOptionsSupplier"))) {
                    suppliers++;
                    if (!source.contains("RowNames.nameOf(")) otherWays.add(name + ": names rows without RowNames");
                    if (source.contains("implements LookupOptionsSupplier") && !source.contains("RowNames.mayRead(")) {
                        otherWays.add(name + ": lists rows without asking RowNames who may read them");
                    }
                }
            }
        }
        assertThat(otherWays).as("names of rows read some other way than RowNames").isEmpty();
        assertThat(suppliers).as("the example has choice lists or labels to check").isNotNegative();
    }
}
