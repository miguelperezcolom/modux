package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateadr.GenerateAdrsUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.GenerateHlaUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The decisions of the model as ADR files. */
@SpringBootTest
class AdrDocumentsTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateAdrsUseCase adrs;
    @Autowired GenerateHlaUseCase hla;
    @TempDir Path tmp;

    private static final String MODEL = """
            projects:
            - {id: shop, name: Shop, packageName: com.acme.shop}
            externalSystems:
            - {id: bank, name: Bank, decisionIds: [d1]}
            requirements:
            - {id: once, name: Paid once, resolvedByIds: [d2]}
            decisions:
            - {id: d1, name: Charge at once, decision: The answer waits for the bank., status: ACCEPTED, source: Meeting of March}
            - id: d2
              name: Charge later
              decision: "The order is taken.\\n\\nThe bank is asked afterwards."
              rationale: The bank is slow.
              status: ACCEPTED
              supersedesDecisionIds: [d1]
            - {id: d3, name: README, status: PROPOSED}
            """;

    private List<String> write(String model) throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), model).toString());
        return adrs.writeTo(tmp.resolve("adr")).stream().map(f -> f.getFileName().toString()).toList();
    }

    private String read(String file) throws Exception {
        return Files.readString(tmp.resolve("adr").resolve(file));
    }

    @Test
    void eachDecisionHasItsFileAndTheIndexSaysHowTheyStand() throws Exception {
        assertThat(write(MODEL)).containsExactly("charge-at-once.md", "charge-later.md", "d3.md", "README.md");
        assertThat(read("README.md")).endsWith("""
                | Decision | Status |
                |---|---|
                | [Charge at once](charge-at-once.md) | Superseded by [Charge later](charge-later.md) |
                | [Charge later](charge-later.md) | Accepted |
                | [README](d3.md) | Proposed |
                """);
        assertThat(read("charge-later.md")).endsWith("""
                # Charge later

                ## Status

                Accepted

                ## Decision

                The order is taken.

                The bank is asked afterwards.

                ## Why

                The bank is slow.

                ## Supersedes

                - [Charge at once](charge-at-once.md)

                ## What rests on it

                - Paid once (requirement)
                """);
        assertThat(read("charge-at-once.md")).contains("- Bank (external system)", "Meeting of March");
        assertThat(hla.render()).contains("| SUPERSEDED by **Charge later** |");
    }

    @Test
    void onlyItsOwnFilesAreWrittenAgainOrRemoved() throws Exception {
        write(MODEL);
        Files.writeString(tmp.resolve("adr/0001-by-hand.md"), "# Ours\n");
        assertThat(write(MODEL.replace("Charge later", "Charge tomorrow"))).contains("charge-tomorrow.md");
        assertThat(tmp.resolve("adr/charge-later.md")).doesNotExist();
        assertThat(read("0001-by-hand.md")).isEqualTo("# Ours\n");

        Files.writeString(tmp.resolve("adr/README.md"), "# Our index\n");
        assertThatThrownBy(() -> write(MODEL)).hasMessageContaining("README.md");
        assertThat(tmp.resolve("adr/charge-tomorrow.md")).exists();
        assertThat(read("README.md")).isEqualTo("# Our index\n");
    }
}
