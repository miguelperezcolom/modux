package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.check.CheckModelUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * X-03: one code-table entry generates a table with the standard columns (code, description, active,
 * sequence, the scope) and its own, a unique code (per scope), its CRUD screen and GET /lov/{name}.
 * X-04: a model's mixins add their fields before its own.
 */
@SpringBootTest
class CodeTablesAndMixinsGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/code-tables-mixins.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @Autowired CheckModelUseCase checkModel;

    @Test
    void aCodeTableIsATableAScreenAndAListOfValues(@TempDir Path tmp) throws Exception {
        var output = generate(tmp);

        var baseline = flat(read(output, "V1__baseline.sql"));
        assertThat(baseline).contains("CREATE TABLE IF NOT EXISTS genre_entity (",
                "col_code varchar(255)", "col_description varchar(255)", "col_active boolean", "col_sequence integer",
                "col_colour varchar(255)",
                "CREATE UNIQUE INDEX IF NOT EXISTS ux_genre_entity_code ON genre_entity (col_code);",
                "CREATE UNIQUE INDEX IF NOT EXISTS ux_shelf_location_entity_scope_id_code ON shelf_location_entity (col_scope_id, col_code);");
        // a mixin on a code table: the audit columns are there too
        var shelf = baseline.substring(baseline.indexOf("CREATE TABLE IF NOT EXISTS shelf_location_entity"));
        assertThat(shelf.substring(0, shelf.indexOf(");"))).contains("col_created_by", "col_created_at", "col_floor integer");

        // its CRUD screen, with no menu entry needed
        assertThat(read(output, "ShelfLocationViewModel.java")).contains("Integer floor;");
        assertThat(flat(read(output, "GenreViewModel.java"))).contains("String code;", "Boolean active;");

        // the list of values
        var lov = flat(read(output, "CatalogueLovController.java"));
        assertThat(lov).contains("@RequestMapping(\"/lov\")", "case \"genre\" ->", "genreRows.findLov()",
                "case \"shelflocation\" ->", "shelfLocationRows.findLov(scopeId)");
        assertThat(flat(read(output, "GenreEntityRepository.java"))).contains(
                "where (e.active is null or e.active = true) order by e.sequence asc nulls last, e.code asc",
                "java.util.List<GenreEntity> findLov();");
        assertThat(flat(read(output, "ShelfLocationEntityRepository.java"))).contains(
                "and e.scopeId = :scopeId", "findLov(@org.springframework.data.repository.query.Param(\"scopeId\") String scopeId)");

        // a field referencing the code table picks a genre
        assertThat(flat(read(output, "BookViewModel.java"))).contains("GenreIdLabelSupplier.class) String genre;");

        // no domain events or use-case files of its own beyond the generated CRUD
        try (Stream<Path> walk = Files.walk(output)) {
            assertThat(walk.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("Genre") && n.contains("Event")))
                    .isEmpty();
        }

        // the code table is sugar: nothing is written to the model, and its references resolve
        assertThat(repository.findById("ct-genre", AggregateEntity.class)).isEmpty();
        assertThat(checkModel.check()).isEmpty();
    }

    @Test
    void aMixinAddsItsFieldsBeforeTheModelsOwn(@TempDir Path tmp) throws Exception {
        var output = generate(tmp);

        var book = flat(read(output, "Book.java"));
        assertThat(book).contains("String createdBy;", "LocalDateTime createdAt;", "String title;");
        assertThat(book.indexOf("String createdBy;")).isLessThan(book.indexOf("String title;"));
        assertThat(flat(read(output, "V1__baseline.sql"))).contains("col_created_by varchar(255)", "col_created_at timestamp");
    }

    private Path generate(Path tmp) {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("library", output.toString(), null, false));
        return output;
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".").replace("< ", "<");
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().contains("/src/main/"))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
