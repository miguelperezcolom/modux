package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkshopEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A workshop is read, and what it leaves open is only advice. */
@SpringBootTest
class WorkshopTest {

    @Autowired CommonFileRepository repository;
    @Autowired ModelLintService lint;
    @TempDir Path tmp;

    @Test
    void whatIsNotInTheModelYetIsSaidAndStopsNothing() throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), """
                projects:
                - {id: lib, name: Library, packageName: com.acme.lib}
                boundedContexts:
                - {id: bc, name: Loans, domainEventIds: [lent]}
                domainEvents:
                - {id: lent, name: BookLent}
                workshops:
                - id: ws
                  name: "Préstamos: ¿cómo?"
                  boundedContextId: bc
                  notes:
                  - {id: a, kind: EVENT, text: Book lent, elementId: lent}
                  - {id: b, kind: COMMAND, text: Lend a book}
                  - {id: c, kind: HOTSPOT, text: "And with three already?"}
                """).toString());

        assertThat(repository.findAllOfType(WorkshopEntity.class).get(0).notes()).hasSize(3);
        var about = lint.lint().stream().filter(f -> "ws".equals(f.elementId())).toList();
        assertThat(about).extracting(LintFinding::ruleId).containsExactlyInAnyOrder("workshop-open-hotspots", "workshop-sketches");
        assertThat(about).allMatch(f -> f.severity() == LintSeverity.INFO);
        assertThat(about).anyMatch(f -> f.message().contains("And with three already?"));
    }
}
