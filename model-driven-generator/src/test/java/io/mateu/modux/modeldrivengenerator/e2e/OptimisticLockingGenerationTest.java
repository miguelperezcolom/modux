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
 * X-18: {@code optimisticLockingEnabled} really emits a version — a column, {@code @Version} on the
 * JPA entity, carried by the domain, the DTO, the form and the update command — and an edit made on a
 * stale version answers 409 (as does a race the database detects).
 */
@SpringBootTest
class OptimisticLockingGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/optimistic-locking.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void theVersionTravelsFromTheRowToTheFormAndBack(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("lending", output.toString(), null, false));

        assertThat(flat(read(output, "V1__baseline.sql"))).contains("row_version bigint DEFAULT 0");
        assertThat(flat(read(output, "MemberEntity.java"))).contains("@jakarta.persistence.Version @Column(name = \"row_version\") Long version;");
        assertThat(flat(read(output, "Member.java"))).contains("Long version;");
        assertThat(flat(read(output, "MemberDto.java"))).contains("Long version)");
        assertThat(flat(read(output, "UpdateMemberCommand.java"))).contains("Long version)");

        var viewModel = flat(read(output, "MemberViewModel.java"));
        assertThat(viewModel).contains("@io.mateu.uidl.annotations.Hidden Long version;", "version = dto.version();", "name, version));");

        var update = flat(read(output, "UpdateMemberUseCase.java"));
        assertThat(update).contains("if (command.version() != null && !command.version().equals(entity.getVersion()))",
                "BusinessRuleException.conflict(");

        assertThat(flat(read(output, "MemberDBRepository.java"))).contains("entity.getVersion())", "domain.getVersion())");
        // the JDBC read path selects the version too
        var copyRepo = flat(read(output, "CopyDBRepository.java"));
        assertThat(copyRepo).contains("col_shelf, row_version FROM copy_entity", "rs.getObject(\"row_version\", Long.class)");
        assertThat(flat(read(output, "CopyDBQueryService.java"))).contains("row_version FROM copy_entity WHERE id = ?");
        assertThat(flat(read(output, "R__get_procs.sql"))).contains("row_version AS \"version\"");

        assertThat(flat(read(output, "BusinessRuleExceptionHandler.java"))).contains(
                "@ExceptionHandler(org.springframework.dao.OptimisticLockingFailureException.class)");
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
