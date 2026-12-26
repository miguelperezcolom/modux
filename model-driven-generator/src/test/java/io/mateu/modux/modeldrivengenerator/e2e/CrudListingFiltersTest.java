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
 * The listing of an aggregate is narrowed by its fields with a closed list of values, in SQL or
 * through JPA; and an optional text that was emptied is no value: it passes its validations and
 * does not clash with another empty one.
 */
@SpringBootTest
class CrudListingFiltersTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/contacts.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void theListingIsNarrowedByTheEnumFields(@TempDir Path tmp) throws Exception {
        var output = generate(tmp, Files.readString(MODEL));
        assertThat(read(output, "ContactFilters.java").replaceAll("\\s+", " ")).contains("java.util.Set<com.example.contacts.contacts.domain.aggregates.contact.vo.Type> type = java.util.Set.of();");
        assertThat(read(output, "ContactCrudOrchestrator.java")).contains("ContactFilters,").doesNotContain("NoFilters");
        assertThat(read(output, "ContactCrudAdapter.java")).contains("ContactFilters filters").doesNotContain("NoFilters");
        assertThat(read(output, "ContactDBQueryService.java")).contains("col_type IN (").contains("f.type.forEach(v -> params.add(v.name()))");
    }

    @Test
    void theListingReadThroughJpaIsNarrowedToo(@TempDir Path tmp) throws Exception {
        var output = generate(tmp, Files.readString(MODEL).replace("packageName:", "dataAccess: \"JPA\"\n  packageName:"));
        assertThat(read(output, "ContactDBQueryService.java")).contains("f.type.stream()").contains("String.valueOf(e.getType())");
    }

    @Test
    void anEmptiedOptionalTextIsNoValue(@TempDir Path tmp) throws Exception {
        var aggregate = read(generate(tmp, Files.readString(MODEL)), "Contact.java").replaceAll("\\s+", " ");
        assertThat(aggregate).contains("this.email == null || this.email.isBlank() || this.email.matches(")
                .contains("p.email = email == null || email.isBlank() ? null : email;")
                .contains("this.email = email == null || email.isBlank() ? null : email;")
                .contains("p.name = name;");
    }

    private Path generate(Path tmp, String model) throws Exception {
        var store = Files.writeString(tmp.resolve("store.yaml"), model);
        repository.loadFrom(store.toString());
        var output = tmp.resolve("out");
        generateCode.handle(new GenerateCodeCommand("contacts", output.toString(), null, false));
        return output;
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            return Files.readString(walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().contains("/src/main/")).findFirst()
                    .orElseThrow(() -> new AssertionError(fileName + " was not generated")));
        }
    }
}
