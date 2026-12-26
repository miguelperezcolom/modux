package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EtlFlowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.NoteEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NotGeneratedRulesTest {

    @Test
    void what_generates_nothing_is_said() {
        var findings = NotGeneratedRules.check(List.of(EtlFlowEntity.builder().id("etl").name("SyncOrders").build(),
                NoteEntity.builder().id("n").text("a note says so by itself").build()));

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.elementName()).isEqualTo("SyncOrders");
            assertThat(f.severity()).isEqualTo(LintSeverity.WARNING);
            assertThat(f.message()).contains("only documentation", "a projection reads an external table");
        });
    }
}
