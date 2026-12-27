package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ComputedRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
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

/** {@code computed}: a field worked out from others ({@code stores/computed.yaml}). */
@SpringBootTest
class ComputedFieldsTest {

    static final Path MODEL = Path.of("src/test/resources/stores/computed.yaml").toAbsolutePath();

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
    void each_one_after_those_it_needs() throws Exception {
        generate(MODEL);
        assertThat(file("Hire.java")).containsSubsequence("publicvoidcompute(){",
                "this.price=this.days==null||this.pricePerDay==null?null:java.math.BigDecimal.valueOf(this.days).multiply(this.pricePerDay);",
                "this.total=this.price==null||this.insurance==null?null:this.price.add(this.insurance);",
                "this.back=this.start==null||this.days==null?null:this.start.plusDays(this.days);",
                "java.time.temporal.ChronoUnit.DAYS.between(this.paidUntil,this.back);",
                "privatevoidcheckInvariants(){compute();");
    }

    @Test
    void in_a_copy_of_what_another_system_keeps_too() throws Exception {
        var text = Files.readString(Path.of("../sample/patterns/relevo/model-driven-store.yaml"));
        var field = "- {id: \"p-tot\"";
        assertThat(text).contains(field);
        repository.loadFrom(Files.writeString(out.resolve("model.yaml"), text.replace(field, "- {id: \"p-double\", name: \"doble\", basicType: true, type: \"integer\", computed: \"numero * 2\"}\n  " + field)).toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("relevo", out.toString(), null, false));
        assertThat(file("PedidoDBRepository.java")).containsSubsequence("whole.compute();", "entity.setDoble(whole.getDoble());", "repository.saveAndFlush(entity)");
        assertThat(file("PedidoEntity.java")).contains("@lombok.Setter@Column(name=\"col_doble\")Integerdoble;");
    }

    @Test
    void nobody_has_to_give_it() throws Exception {
        generate(MODEL);
        assertThat(file("TakeHireUseCase.java")).contains("Hire.of(null,null,command.start(),command.days(),null,command.paidUntil(),null,command.pricePerDay(),command.insurance())");
        // and a generic edit does not write over it
        assertThat(file("UpdateHireUseCase.java")).contains("entity.getTotal()").doesNotContain("command.total()");
        assertThat(ComputedRules.check(repository.allElements())).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "start + days | start + weeks | is not understood",
            "start + days | start + daysToPay | is worked out from itself",
            "start + days | today + days | cannot depend on today",
            "start + days | days * 2 | is not understood",
            "modelId: \"model-hire\"} | modelId: \"model-new-hire\"} | nobody works them out"})
    void what_cannot_be_is_said(String from, String to, String expected) throws Exception {
        var text = Files.readString(MODEL);
        assertThat(text).contains(from);
        var changed = Files.writeString(out.resolve("model.yaml"), text.replace(from, to));
        repository.loadFrom(changed.toString());
        assertThat(ComputedRules.check(repository.allElements())).extracting(LintFinding::message).anyMatch(m -> m.contains(expected));
        if (!expected.startsWith("nobody")) assertThatThrownBy(() -> generate(changed)).hasStackTraceContaining(expected);
    }

    private void generate(Path model) {
        repository.loadFrom(model.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("rental", out.toString(), null, false));
    }

    /** Without its spaces: how it is laid out depends on where it is generated. */
    private String file(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.getFileName().toString().equals(name)).findFirst().orElseThrow()).replaceAll("\\s+", "");
        }
    }
}
