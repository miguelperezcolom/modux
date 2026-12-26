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
 * X-01 beyond plain aggregates: an event-sourced aggregate scoped on its snapshot (and its history),
 * child rows through their parent, a read model that declares the scope field, and the scope
 * selector on the app's header (read back from Mateu's app state).
 */
@SpringBootTest
class ScopesEverywhereGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/scopes-everywhere.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void scopeReachesEventSourcedChildRowsReadModelsAndTheShell(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("rental", output.toString(), null, false));

        var es = flat(read(output, "ContractEventSourcedRepository.java"));
        assertThat(es).contains("final ContractAccess access;",
                "if (current.isPresent() && !access.visible(current.get())) { return Optional.empty(); }",
                "access.prepare(entity,",
                "repository.findAll().stream().filter(access::visible)",
                ".forEach(access::checkVisible)");
        assertThat(read(output, "ContractEntity.java")).contains("col_branch_id");
        assertThat(flat(read(output, "ContractHistoryListing.java"))).contains(".filter(e -> reachable.contains(e.getAggregateId()))");

        assertThat(flat(read(output, "DamageDBQueryService.java"))).contains(
                "return inReach(repository.findByParentIdOrderByLineNoAsc(Long.valueOf(parentId))).stream()",
                "return inReach(repository.findByPartOrderByParentIdAscLineNoAsc(part)).stream()",
                "parents.findAllById(ids).stream().filter(access::visible)");

        assertThat(flat(read(output, "VehicleAvailabilityReadModelDBQueryService.java"))).contains(
                "final com.example.rental.fleet.application.out.ScopeContext scopes;",
                ".filter(row -> scopes.canSee(row.branchId()))");
        // listed as global: every branch sees it
        assertThat(read(output, "ModelCatalogueReadModelDBQueryService.java")).doesNotContain("ScopeContext");

        assertThat(flat(read(output, "Home.java"))).contains(
                "@io.mateu.uidl.annotations.AppContext(label = \"Branch\") HomeScopeOptions branchId;");
        assertThat(flat(read(output, "HomeScopeOptions.java"))).contains("implements LookupOptionsSupplier",
                "new TreeSet<>(scopes.granted())", "modux.scope.values");
        assertThat(flat(read(output, "RequestScopeContext.java"))).contains(
                "fromAppState(request.getAttribute(\"payload_run_action_rq\"))", "map.get(FIELD)");
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".");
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
