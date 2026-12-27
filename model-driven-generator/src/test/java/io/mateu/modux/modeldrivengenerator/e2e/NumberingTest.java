package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.NumberingRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The numbers the system gives to what is new: per scope, year or field, and with a pattern ({@code stores/numbering.yaml}). */
@SpringBootTest
class NumberingTest {

    static final Path MODEL = Path.of("src/test/resources/stores/numbering.yaml").toAbsolutePath();

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;
    @Autowired
    CommonFileRepository repository;
    @TempDir
    Path out;

    @AfterEach
    void back() {
        repository.loadFrom(MODEL.toString());
    }

    @Test
    void each_series_counts_on_its_own() throws Exception {
        generate(MODEL);
        assertThat(file("RentalDBRepository.java")).contains(
                "sequences.numbered(\"Rental.number\"+\"|\"+entity.scope()+\"|\"+day.getYear(),",
                "sequences.numbered(\"Rental.contract\"+\"|\"+entity.scope()+\"|\"+entity.getKind(),",
                // each scope, when nothing is said and there are scopes
                "sequences.numbered(\"Rental.turn\"+\"|\"+entity.scope(),n->Math.toIntExact(n))");
        assertThat(file("TicketDBRepository.java")).contains("sequences.numbered(\"Ticket.number\",n->Math.toIntExact(n))").doesNotContain("varday");
    }

    @Test
    void only_what_is_new_takes_one_in_the_transaction_that_saves_it() throws Exception {
        generate(MODEL);
        assertThat(file("RentalDBRepository.java")).containsSubsequence("@org.springframework.transaction.annotation.TransactionalpublicRentalIdsave(",
                // its scope is known by then
                "access.prepare(", "if(entity.getId()==null){", "domain.takeNumber(", "entity.setNumber(domain.getNumber());", "entity.setLabel(domain.getLabel());", "repository.save");
        assertThat(file("OpenRentalUseCase.java")).contains("Rental.of(command.branchId(),null,null,null,command.kind(),null)");
        assertThat(file("DeskSequenceRepository.java")).contains("onconflictdonothing");
        assertThat(NumberingRules.check(repository.allElements())).isEmpty();
    }

    @Test
    void a_shared_schema_alone_has_scopes_too() throws Exception {
        var text = Files.readString(MODEL);
        var changed = text.replaceFirst("(?m)^( *)scope: \\{.*}$", "$1tenancyStrategy: \"SHARED_SCHEMA\"");
        assertThat(changed).isNotEqualTo(text);
        repository.loadFrom(Files.writeString(out.resolve("model.yaml"), changed).toString());
        assertThat(NumberingRules.check(repository.allElements())).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{scope}-{yyyy}-{n:4} | {scope}-{yyyy} | has no {n} | ERROR",
            "{scope}-{yyyy}-{n:4} | {hotel}-{yyyy}-{n} | '{hotel}' is neither | ERROR",
            "{scope}-{yyyy}-{n:4} | {scope}-{n:4} | the same number will come twice | WARNING",
            "\"SCOPE\", \"kind\" | \"SCOPE\", \"colour\" | is numbered per 'colour' | ERROR",
            "name: \"number\", basicType: true, type: \"string\" | name: \"number\", basicType: true, type: \"integer\" | it has to be a text | ERROR",
            "type: \"integer\", systemValue: \"SEQUENCE\"} | type: \"integer\", numbering: {pattern: \"{n}\"}} | nothing gives it a number | ERROR",
            "globalAggregateIds: [\"ticket\"] | globalAggregateIds: [\"ticket\", \"rental\"] | the aggregate has none | ERROR"})
    void what_cannot_be_is_said(String from, String to, String expected, LintSeverity severity) throws Exception {
        var text = Files.readString(MODEL);
        assertThat(text).contains(from);
        var changed = Files.writeString(out.resolve("model.yaml"), text.replace(from, to));
        repository.loadFrom(changed.toString());
        assertThat(NumberingRules.check(repository.allElements())).filteredOn(f -> f.severity() == severity).extracting(LintFinding::message).anyMatch(m -> m.contains(expected));
        if (severity == LintSeverity.ERROR && !expected.startsWith("nothing")) assertThatThrownBy(() -> generate(changed)).hasStackTraceContaining(expected);
    }

    private void generate(Path model) {
        repository.loadFrom(model.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("desk", out.toString(), null, false));
    }

    /** Without its spaces: how it is laid out depends on where it is generated. */
    private String file(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.getFileName().toString().equals(name)).findFirst().orElseThrow()).replaceAll("\\s+", "");
        }
    }
}
