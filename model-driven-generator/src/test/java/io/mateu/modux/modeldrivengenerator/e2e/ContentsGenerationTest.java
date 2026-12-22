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
 * Contents: a {@code file} field with a content type keeps a reference to a file in a content store,
 * with who sees it, its links and where each environment keeps it. What the generated code does when
 * it runs is not here: only that every piece is generated and wired.
 */
@SpringBootTest
class ContentsGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/contents.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void aFileFieldWithAContentTypeIsUploadedKeptProtectedAndServed(@TempDir Path tmp) throws Exception {
        // MODUX_KEEP_OUTPUT keeps what was generated, to build and run it by hand
        var kept = System.getenv("MODUX_KEEP_OUTPUT");
        var output = kept != null ? Path.of(kept) : tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());

        generateCode.handle(new GenerateCodeCommand("rental", output.toString(), null, false));

        // the field: an upload of its type; one without a type stays a text
        assertThat(read(output, "ContractViewModel.java")).contains(
                "@io.mateu.uidl.annotations.FileUpload(storage = \"ct-signed-contract\", accept = \"application/pdf\", maxBytes = 20971520L)",
                "signed = com.example.rental.fleet.infra.in.ui.FleetContentUploads.shown(dto.signed());");
        assertThat(read(output, "BrandViewModel.java")).contains("String logo;").doesNotContain("FileUpload");
        assertThat(read(output, "BrandDBRepository.java")).doesNotContain("contents");
        assertThat(read(output, "ContractRow.java")).doesNotContain("signed");

        // the row: a reference fits, and it is checked, attached and released with it
        var baseline = read(output, "V1__baseline.sql");
        assertThat(baseline).contains("col_signed varchar(2000)", "col_logo varchar(255)", "fleet_content", "fleet_content_grant",
                "CREATE UNIQUE INDEX IF NOT EXISTS ix_fleet_content_link ON fleet_content_link (token_hash)");
        assertThat(read(output, "ContractDBRepository.java")).contains(
                "entity.setSigned(contents.check(\"ct-signed-contract\", \"Contract\", \"signed\", entity.getId(), entity.getSigned()));",
                "contents.attach(\"Contract\", \"signed\", saved.getId(), saved.scope(), saved.getSigned());",
                "contents.release(\"Contract\"");
        // a row every scope shares gives its contents none
        assertThat(read(output, "CourseDBRepository.java")).contains(
                "contents.attach(\"Course\", \"video\", saved.getId(), null, saved.getVideo());");

        // the model's rules
        assertThat(read(output, "FleetContentTypes.java")).contains(
                "new Type(\"ct-signed-contract\", \"Signed contract\", \"documents\"",
                "new Access(Set.of(\"MANAGER\", \"CLERK\"), Set.of(\"audit\"), Set.of(), Set.of())",
                "new Sharing(Set.of(\"MANAGER\"), Duration.parse(\"P7D\"), 3)",
                "new Type(\"ct-photo\", \"Photo\", \"contents\"");
        assertThat(read(output, "FleetContentAccess.java")).contains(
                "case \"Contract\" -> contractRepository.findById(new ContractId(content.getOwnerId())).isPresent();");
        // a link opens without signing in; nothing else of the contents does
        assertThat(read(output, "SecurityConfig.java")).contains("\"/contents/*/links/**\"").doesNotContain("\"/contents/**\"");

        // where they are kept
        assertThat(read(output, "docker-compose.yml")).contains("chrislusf/seaweedfs:",
                "MODUX_CONTENT_DOCUMENTS_ENDPOINT: http://content-store:8333");
        var prod = read(output, "prod.yaml");
        assertThat(prod).contains("{name: MODUX_CONTENT_DOCUMENTS_ENDPOINT, value: \"https://fsn1.example-objects.com\"}",
                "{name: MODUX_CONTENT_DOCUMENTS_BUCKET, value: \"acme-documents\"}", "{name: rental-content-documents, key: access-key}",
                // the default store, which this environment says nothing about, is installed
                "{name: MODUX_CONTENT_CONTENTS_ENDPOINT, value: \"http://content-store:8333\"}", "name: content-store");
        assertThat(read(output, "staging.yaml")).contains("{name: MODUX_CONTENT_DOCUMENTS_ENDPOINT, value: \"http://content-store:8333\"}");
        assertThat(read(output, "targets.json")).contains("\"contentSecret\"", "rental-content-documents");
    }

    @Test
    void aModelWithoutContentTypesGetsNothingOfThis(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(Path.of("src/test/resources/stores/tenancy.yaml").toAbsolutePath().normalize().toString());

        generateCode.handle(new GenerateCodeCommand("rental", output.toString(), null, false));

        try (Stream<Path> walk = Files.walk(output)) {
            assertThat(walk.map(p -> p.getFileName().toString())).noneMatch(n -> n.contains("ContentStore"));
        }
        assertThat(read(output, "docker-compose.yml")).doesNotContain("content-store");
        assertThat(read(output, "SecurityConfig.java")).doesNotContain("/contents/");
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            var text = Files.readString(file);
            // the generated Java is formatted: its line breaks say nothing
            return fileName.endsWith(".java")
                    ? text.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".") : text;
        }
    }
}
