package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code audited: true}: each change of a row, written down with it ({@code stores/audited.yaml}). */
@SpringBootTest
class HistoryGenerationTest {

    static final Path MODEL = Path.of("src/test/resources/stores/audited.yaml").toAbsolutePath();

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;
    @Autowired
    CommonFileRepository repository;
    @TempDir
    Path out;

    @BeforeEach
    void generate() {
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("shop", out.toString(), null, false));
    }

    @Test
    void it_is_written_down_in_the_transaction_of_the_change() throws Exception {
        var code = file("CustomerDBRepository.java").orElseThrow();
        assertThat(code).contains("@org.springframework.transaction.annotation.TransactionalpublicCustomerIdsave(",
                "@org.springframework.transaction.annotation.TransactionalpublicvoiddeleteAllById(");
        // before saving, which overwrites what the row said
        assertThat(code).containsSubsequence(".map(history::said)", "varsaved=repository.save", "history.saved(saved,saidBefore)");
        assertThat(code).containsSubsequence("forEach(history::deleted)", "repository.deleteAllById(");
        try (var files = Files.walk(out)) {
            assertThat(files.filter(f -> f.toString().endsWith(".sql")).map(HistoryGenerationTest::read)).anyMatch(sql -> sql.contains("modux_history"));
        }
    }

    @Test
    void what_personal_data_said_is_not() throws Exception {
        // the contacts, for what they have inside
        assertThat(file("CustomerHistory.java").orElseThrow()).contains("PERSONAL=Set.of(\"phone\",\"contacts\")", "said.put(\"discounts\",History.rows(");
    }

    @Test
    void only_of_the_audited_ones() throws Exception {
        assertThat(file("NoteHistory.java")).isEmpty();
        assertThat(file("NoteDBRepository.java").orElseThrow()).doesNotContain("history");
    }

    /** Without its spaces: how it is laid out depends on where it is generated. */
    private Optional<String> file(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return files.filter(f -> f.getFileName().toString().equals(name)).findFirst().map(f -> read(f).replaceAll("\\s+", ""));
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
