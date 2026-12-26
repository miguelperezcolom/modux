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
 * Tenancy with a shared schema (X-01) and row-level access policies (X-02) generate code: they were
 * declared in the metamodel and read only by the HLA document and the lint.
 */
@SpringBootTest
class TenancyGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/tenancy.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void everyScopedRowCarriesItsScopeAndEveryReadAndWriteGoesThroughItsAccess(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());

        generateCode.handle(new GenerateCodeCommand("rental", output.toString(), null, false));

        // the column: added to the scoped tables, the model's own field reused, none on the global one
        var baseline = read(output, "V1__baseline.sql");
        assertThat(section(baseline, "vehicle_entity")).contains("col_branch_id varchar(255)");
        assertThat(section(baseline, "contract_entity")).containsOnlyOnce("col_branch_id");
        assertThat(section(baseline, "brand_entity")).doesNotContain("branch");
        assertThat(read(output, "VehicleEntity.java")).contains("@Column(name = \"col_branch_id\")", "public String scope()",
                "public void assignScope(String scope)");
        assertThat(read(output, "ContractEntity.java")).containsOnlyOnce("String branchId;");
        assertThat(read(output, "BrandEntity.java")).doesNotContain("scope");

        // the port and its request-based implementation
        assertThat(read(output, "ScopeContext.java")).contains("String FIELD = \"branchId\";", "default boolean canSee(String scope)");
        assertThat(read(output, "RequestScopeContext.java")).contains("\"branches\"", "\"X-Scope\"", "modux.scope.grants.",
                "\"SYSTEM,SISTEMA\"");

        // the policies, compiled; the scope check in the same place
        var vehicleAccess = flat(read(output, "VehicleAccess.java"));
        assertThat(vehicleAccess).contains("if (!scopes.canSee(e.scope())) { return false; }",
                "(blank(e.getRegion()) || subject(\"regions\").has(e.getRegion()))",
                "e.assignScope(existing != null ? existing.scope() : scopeForNew(e.scope()));");
        assertThat(flat(read(output, "ContractAccess.java"))).contains(
                "(subject(\"username\").has(e.getDeskUser()) || currentUser.hasRole(\"MANAGER\"))");

        // the adapters: reads filtered, writes prepared, deletes checked, natural keys per scope
        var vehicleRepo = flat(read(output, "VehicleDBRepository.java"));
        assertThat(vehicleRepo).contains("repository.findById(id.value()).filter(access::visible)",
                "access.prepare(entity,", "forEach(access::checkVisible)",
                "repository.findAllByPlate(plate).stream().filter(access::visible).findFirst()");
        assertThat(read(output, "VehicleEntityRepository.java")).contains("List<VehicleEntity> findAllByPlate(String plate)");
        assertThat(flat(read(output, "VehicleDBQueryService.java"))).contains(".filter(access::visible)");
        // a JDBC listing with a policy reads through JPA (the policy is a Java predicate)
        assertThat(read(output, "ContractDBQueryService.java")).contains("ContractEntityRepository repository")
                .doesNotContain("JdbcTemplate");
        // a JDBC listing without one filters by scope in the SQL
        assertThat(read(output, "TariffDBQueryService.java")).contains("scopeCondition(where, params);", "col_branch_id IN (");
        // the global table is untouched
        assertThat(read(output, "BrandDBRepository.java")).doesNotContain("access");
        try (Stream<Path> walk = Files.walk(output)) {
            assertThat(walk.map(p -> p.getFileName().toString())).doesNotContain("BrandAccess.java");
        }
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".");
    }

    private static String section(String sql, String table) {
        var start = sql.indexOf("CREATE TABLE IF NOT EXISTS " + table);
        return sql.substring(start, sql.indexOf(");", start));
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
