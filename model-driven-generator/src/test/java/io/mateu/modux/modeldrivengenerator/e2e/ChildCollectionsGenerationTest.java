package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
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
 * X-10: a field holding a collection of a child entity is stored as rows of a child table with a
 * foreign key to its aggregate (not as a JSON column), mapped with {@code @OneToMany}, queryable by
 * parent and by any column (a date range), and still edited in the form as an inline grid.
 */
@SpringBootTest
class ChildCollectionsGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/child-collections.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void storesTheCollectionAsChildRowsWithAForeignKey(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());

        generateCode.handle(new GenerateCodeCommand("inventory", output.toString(), null, false));

        // the child table: own id, the parent's id as a cascading foreign key, the position, the columns
        var baseline = flat(read(output, "V1__baseline.sql"));
        assertThat(baseline).contains(
                "CREATE TABLE IF NOT EXISTS price (",
                "parent_id bigint", "line_no integer", "col_valid_from date", "col_amount numeric(19, 4)",
                "CONSTRAINT fk_price_parent FOREIGN KEY (parent_id) REFERENCES price_list_entity (id) ON DELETE CASCADE",
                "CREATE INDEX IF NOT EXISTS ix_price_parent ON price (parent_id, line_no);",
                "CREATE SEQUENCE IF NOT EXISTS price_sequence");
        // the aggregate's own table has no column for the collection
        var aggregateTable = baseline.substring(baseline.indexOf("CREATE TABLE IF NOT EXISTS price_list_entity"));
        assertThat(aggregateTable.substring(0, aggregateTable.indexOf(");"))).doesNotContain("col_prices");
        // the child table comes after its parent's (the foreign key needs it)
        assertThat(baseline.indexOf("TABLE IF NOT EXISTS price_list_entity")).isLessThan(baseline.indexOf("TABLE IF NOT EXISTS price ("));

        var parent = flat(read(output, "PriceListEntity.java"));
        assertThat(parent).contains(
                "@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)",
                "@JoinColumn(name = \"parent_id\", nullable = false)",
                "@OrderColumn(name = \"line_no\")",
                "java.util.List<PriceEntity> prices");

        var child = flat(read(output, "PriceEntity.java"));
        assertThat(child).contains("@Table(name = \"price\")",
                "@Column(name = \"parent_id\", insertable = false, updatable = false)",
                "java.time.LocalDate validFrom;", "java.math.BigDecimal amount;",
                "public static List<PriceEntity> fromJson(String json)");

        // queries by parent and by a date range, behind a port the application can use
        assertThat(flat(read(output, "PriceEntityRepository.java"))).contains(
                "List<PriceEntity> findByParentIdOrderByLineNoAsc(Long parentId);",
                "findByValidFromBetweenOrderByParentIdAscLineNoAsc(java.time.LocalDate from, java.time.LocalDate to)",
                "findBySkuOrderByParentIdAscLineNoAsc(String sku)");
        assertThat(flat(read(output, "PriceQueryService.java"))).contains(
                "List<PriceDto> findByParent(String parentId);",
                "List<PriceDto> findByValidFromBetween(java.time.LocalDate from, java.time.LocalDate to);",
                "List<PriceDto> findByParentAndValidFromBetween(");
        assertThat(flat(read(output, "PriceDBQueryService.java"))).contains("implements PriceQueryService");

        // the repository converts the domain's JSON to rows and back
        var repo = flat(read(output, "PriceListDBRepository.java"));
        assertThat(repo).contains("PriceEntity.fromJson(domain.getPrices())", "PriceEntity.toJson(entity.getPrices())");

        // the JDBC read path never selects a column for the collection and loads the rows apart
        var jdbcRepo = flat(read(output, "StockCountDBRepository.java"));
        assertThat(jdbcRepo).contains("linesRows.findByParentIdOrderByLineNoAsc(entity.getId())", ".map(this::withChildren)");
        assertThat(jdbcRepo).doesNotContain("col_lines");
        var jdbcQuery = flat(read(output, "StockCountDBQueryService.java"));
        assertThat(jdbcQuery).contains("CountLineEntity.toJson(linesRows.findByParentIdOrderByLineNoAsc(rs.getLong(\"id\")))");
        assertThat(jdbcQuery).doesNotContain("col_lines");

        // the form edits it as an inline grid of the child's fields
        var viewModel = flat(read(output, "PriceListViewModel.java"));
        assertThat(viewModel).contains("@InlineEditing", "List<PriceFila> prices");
        assertThat(flat(read(output, "PriceFila.java"))).contains("LocalDate validFrom;", "BigDecimal amount;");

        // the domain side of the entity is a plain record, not a second JPA entity on the same table
        var domainPrice = read(output, "Price.java");
        assertThat(domainPrice).contains("public record Price(").doesNotContain("@Entity", "@Embeddable");
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")");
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
