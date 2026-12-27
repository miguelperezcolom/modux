package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.JobRules;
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

/** What runs once for each scope, at a time or when its day is closed ({@code stores/jobs-per-scope.yaml}). */
@SpringBootTest
class JobsPerScopeTest {

    static final Path MODEL = Path.of("src/test/resources/stores/jobs-per-scope.yaml").toAbsolutePath();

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
    void one_run_for_each_scope_and_one_that_fails_does_not_stop_the_rest() throws Exception {
        generate(MODEL);
        assertThat(file("NightScheduler.java")).contains("@Scheduled(cron=\"${NIGHT_CRON:003***}\")", "scopes.all().forEach(this::in);",
                "catch(RuntimeExceptione){LOG.error(", "system.setDetails(newcom.example.jobs.desk.application.out.ScopeContext.Only(scope));");
        assertThat(file("RequestScopeContext.java")).contains("auth.getDetails()instanceofOnlyonly){returnonly.scope();}");
        assertThat(file("KeptScopes.java")).contains("SELECTDISTINCTcol_codeFROMbranch_entity");
        assertThat(JobRules.check(repository.allElements())).isEmpty();
    }

    @Test
    void after_the_day_is_closed_and_stored_and_apart_from_it() throws Exception {
        generate(MODEL);
        assertThat(file("DayClosedScheduler.java")).doesNotContain("@Scheduled(").containsSubsequence(
                "TransactionalEventListener(fallbackExecution=true)", "Propagation.NOT_SUPPORTED)", "BusinessDateRolledrolled",
                "in(rolled.scope());return;", "filter(scope->!dates.hasItsOwn(scope)).forEach(this::in);");
    }

    @Test
    void without_a_place_that_lists_them_they_come_from_the_configuration() throws Exception {
        generate(Files.writeString(out.resolve("model.yaml"), Files.readString(MODEL).replace(", values: {aggregateId: \"branch\", field: \"code\"}", "")));
        assertThat(file("KeptScopes.java")).contains("modux.scope.values").doesNotContain("SELECT");
    }

    @Test
    void a_shared_schema_alone_has_scopes_too() throws Exception {
        var text = Files.readString(MODEL);
        var changed = text.replaceFirst("(?m)^( *)scope: \\{.*}$", "$1tenancyStrategy: \"SHARED_SCHEMA\"");
        assertThat(changed).isNotEqualTo(text);
        repository.loadFrom(Files.writeString(out.resolve("model.yaml"), changed).toString());
        assertThat(JobRules.check(repository.allElements())).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "0 0 3 * * * | 0 3 * * * | is not a cron of six fields | ERROR",
            "BUSINESS_DATE_ROLLED | NIGHT | the only thing it can follow is BUSINESS_DATE_ROLLED | ERROR",
            "after: \"BUSINESS | cronExpression: \"0 0 3 * * *\", after: \"BUSINESS | its cron is not used | WARNING",
            "field: \"code\"} | field: \"colour\"} | which Branch does not have | ERROR",
            "{aggregateId: \"branch\" | {aggregateId: \"nowhere\" | is not an aggregate | ERROR"})
    void what_cannot_be_is_said(String from, String to, String expected, LintSeverity severity) throws Exception {
        var text = Files.readString(MODEL);
        assertThat(text).contains(from);
        repository.loadFrom(Files.writeString(out.resolve("model.yaml"), text.replace(from, to)).toString());
        assertThat(JobRules.check(repository.allElements())).filteredOn(f -> f.severity() == severity).extracting(LintFinding::message).anyMatch(m -> m.contains(expected));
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
