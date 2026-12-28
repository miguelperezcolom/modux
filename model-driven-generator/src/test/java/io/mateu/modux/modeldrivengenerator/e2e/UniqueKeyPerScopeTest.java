package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A unique key of a scoped aggregate counts within each scope, in the index and in its finder ({@code stores/numbering.yaml}). */
@SpringBootTest
class UniqueKeyPerScopeTest {

    static final Path MODEL = Path.of("src/test/resources/stores/numbering.yaml").toAbsolutePath();
    static final String KEY = "uniqueKeys: [[\"branchId\", \"number\"]]";
    static final String OLD = "ux_rental_entity_kind";
    static final String NEW = "ux_rental_entity_branch_id_kind";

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
    void the_scope_comes_first_in_the_index_and_the_finder_sees_only_its_own() throws Exception {
        generate("uniqueKeys: [[\"kind\"]]");
        assertThat(file("V1__baseline.sql")).contains("CREATE UNIQUE INDEX IF NOT EXISTS " + NEW + " ON rental_entity (col_branch_id, col_kind);").doesNotContain(OLD + " ");
        assertThat(file("RentalEntity.java")).contains(NEW, "\"col_branch_id\", \"col_kind\"");
        assertThat(file("RentalEntityRepository.java")).contains("findAllByKind(String kind)").doesNotContain("findFirstByKind");
        assertThat(file("RentalDBRepository.java").replace(" ", "")).contains("repository.findAllByKind(kind).stream().filter(access::visible).findFirst()");
        // the port did not change: who calls it does not notice
        assertThat(file("RentalRepository.java")).contains("java.util.Optional<Rental> findByKind(String kind)");
    }

    @Test
    void a_key_that_names_the_scope_and_a_global_aggregate_stay_as_they_were() throws Exception {
        generate(KEY);
        assertThat(file("V1__baseline.sql")).contains("ux_rental_entity_branch_id_number ON rental_entity (col_branch_id, col_number);");
        assertThat(file("RentalEntityRepository.java")).contains("findFirstByBranchIdAndNumber(");
        generate(KEY, "modelId: \"model-ticket\"}", "modelId: \"model-ticket\", uniqueKeys: [[\"text\"]]}");
        assertThat(file("TicketEntityRepository.java")).contains("findFirstByText(");
        assertThat(file("TicketEntity.java")).contains("columnNames = {\"col_text\"}");
    }

    @Test
    void what_was_generated_before_gets_the_new_index_and_loses_the_old_one() throws Exception {
        generate("uniqueKeys: [[\"kind\"]]");
        var snapshot = out.resolve(".modux/schema-desk.json");
        var before = Files.readString(snapshot);
        var old = before.replace(NEW, OLD).replace("(col_branch_id, col_kind)", "(col_kind)");
        assertThat(old).isNotEqualTo(before);
        Files.writeString(snapshot, old);
        generate("uniqueKeys: [[\"kind\"]]");
        assertThat(file("V2__model_changes.sql")).containsSubsequence(
                "CREATE UNIQUE INDEX IF NOT EXISTS " + NEW + " ON rental_entity (col_branch_id, col_kind);",
                "DROP INDEX IF EXISTS " + OLD + ";");
        generate("uniqueKeys: [[\"kind\"]]");
        try (var files = Files.walk(out)) {
            assertThat(files.map(f -> f.getFileName().toString())).doesNotContain("V3__model_changes.sql");
        }
    }

    @Test
    void a_long_index_name_stays_whole_in_postgres() {
        var name = GenerateCodeUseCase.indexName("ux_" + "a_long_table_name_".repeat(4) + "code");
        assertThat(name).hasSizeLessThanOrEqualTo(63).isNotEqualTo(GenerateCodeUseCase.indexName("ux_" + "a_long_table_name_".repeat(4) + "name"));
    }

    private void generate(String key, String... more) throws Exception {
        var text = Files.readString(MODEL);
        assertThat(text).contains(KEY);
        text = text.replace(KEY, key);
        for (int i = 0; i < more.length; i += 2) {
            assertThat(text).contains(more[i]);
            text = text.replace(more[i], more[i + 1]);
        }
        repository.loadFrom(Files.writeString(out.resolve("model.yaml"), text).toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("desk", out.toString(), null, false));
    }

    private String file(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.getFileName().toString().equals(name)).findFirst().orElseThrow()).replaceAll("\\s+", " ");
        }
    }
}
