package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.check.CheckModelUseCase;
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
 * X-11: a field references an aggregate by {@code referenceAggregateId}, whatever its name (two
 * references to the same aggregate, a self reference): the form picks one, the listing shows its
 * label and a use case loads it. X-12: a composite unique key becomes a unique index, a finder and a
 * 409 on a create or an edit that would repeat it.
 */
@SpringBootTest
class ReferencesAndUniqueKeysGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/references-unique-keys.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @Autowired CheckModelUseCase checkModel;

    @Test
    void explicitReferencesGetAPickerALabelAndALoader(@TempDir Path tmp) throws Exception {
        var output = generate(tmp);

        var viewModel = flat(read(output, "ProductViewModel.java"));
        assertThat(viewModel).contains(
                "@io.mateu.uidl.annotations.Lookup(search = com.example.catalog.catalog.infra.in.ui.suppliers.WarehouseIdOptionsSupplier.class, label = com.example.catalog.catalog.infra.in.ui.suppliers.WarehouseIdLabelSupplier.class) String stockedAt;",
                "WarehouseIdLabelSupplier.class) String returnsTo;",
                "ProductIdLabelSupplier.class) String replacedBy;");

        var listing = flat(read(output, "ProductDBQueryService.java"));
        assertThat(listing).contains("ObjectProvider<com.example.catalog.catalog.application.query.WarehouseQueryService> stockedAtLabels",
                "ObjectProvider<com.example.catalog.catalog.application.query.ProductQueryService> replacedByLabels",
                "label(returnsToLabels, rs.getObject(\"col_returns_to\"))");

        // a use case whose command names the product by an explicit reference loads it by that field
        assertThat(flat(read(output, "RelocateUseCase.java"))).contains("command.item()");

        // a dangling reference is caught by the model check
        assertThat(checkModel.check()).isEmpty();
    }

    @Test
    void aCompositeUniqueKeyIsAnIndexAFinderAndAConflict(@TempDir Path tmp) throws Exception {
        var output = generate(tmp);

        assertThat(flat(read(output, "V1__baseline.sql"))).contains(
                "CREATE UNIQUE INDEX IF NOT EXISTS ux_warehouse_entity_region_code ON warehouse_entity (col_region, col_code);",
                "CREATE UNIQUE INDEX IF NOT EXISTS ux_product_entity_sku ON product_entity (col_sku);");
        assertThat(flat(read(output, "WarehouseEntity.java"))).contains(
                "@jakarta.persistence.UniqueConstraint(name = \"ux_warehouse_entity_region_code\", columnNames = {\"col_region\", \"col_code\"})");
        assertThat(flat(read(output, "WarehouseRepository.java"))).contains(
                "java.util.Optional<Warehouse> findByRegionAndCode(String region, String code);");
        assertThat(flat(read(output, "WarehouseEntityRepository.java"))).contains(
                "java.util.Optional<WarehouseEntity> findFirstByRegionAndCode(String region, String code);");
        assertThat(flat(read(output, "WarehouseDBRepository.java"))).contains(
                "return repository.findFirstByRegionAndCode(region, code).map(this::toDomain);");

        var create = flat(read(output, "CreateWarehouseUseCase.java"));
        assertThat(create).contains("repository.findByRegionAndCode(aggregate.getRegion(), aggregate.getCode())",
                ".filter(other -> !other.getId().equals(aggregate.getId()))",
                "BusinessRuleException.conflict(");
        var update = flat(read(output, "UpdateWarehouseUseCase.java"));
        assertThat(update).contains("repository.findByRegionAndCode(entity.getRegion(), entity.getCode())",
                ".filter(other -> !other.getId().equals(entity.getId()))");
    }

    private Path generate(Path tmp) {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("catalog", output.toString(), null, false));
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
