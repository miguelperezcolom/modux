package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class GenerationRecoveryTest {
    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generator;
    @TempDir Path work;

    private void generate(String name) throws IOException {
        var file = Files.writeString(work.resolve("store.yaml"), """
                projects:
                - {id: portal, name: %s, packageName: com.example.portal, outputPath: generated, serviceIds: [sales]}
                services:
                - {id: sales, name: Sales, moduleIds: [orders-module], port: 8181}
                modules:
                - {id: orders-module, name: Orders, boundedContextId: orders, main: true}
                boundedContexts:
                - {id: orders, name: Orders}
                """.formatted(name));
        repository.loadFrom(file.toString());
        generator.handle(new GenerateCodeCommand("portal", work.resolve("out").toString(), null, true));
    }

    @Test void atomicManifestUsesNormalCreationPermissionsAndPreservesPermissionsOnReplacement() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.getFileStore(work).supportsFileAttributeView("posix"));
        generate("First");
        var manifest = work.resolve("out/.modux/generated-manifest.json");
        var control = Files.createFile(manifest.resolveSibling("control"));
        assertThat(Files.getPosixFilePermissions(manifest)).isEqualTo(Files.getPosixFilePermissions(control));
        var mode = java.nio.file.attribute.PosixFilePermissions.fromString("rw-r-----");
        Files.setPosixFilePermissions(manifest, mode);
        generate("Second");
        assertThat(Files.getPosixFilePermissions(manifest)).isEqualTo(mode);
    }

    @Test void retryRecognizesCompletedWritesAndStillWarnsAboutRealEdits(CapturedOutput output) throws IOException {
        generate("First");
        var root = work.resolve("out");
        var manifest = root.resolve(".modux/generated-manifest.json");
        var json = new ObjectMapper();
        var before = json.readTree(manifest.toFile());
        var custom = Files.writeString(root.resolve("sales/sales-custom/Notes.txt"), "keep this");
        var pom = root.resolve("sales/pom.xml");
        Files.writeString(pom, "hand edit");
        var ignore = root.resolve(".gitignore");
        Files.delete(ignore);
        Files.createDirectory(ignore); // fail after README, before reaching the edited POM
        assertThatThrownBy(() -> generate("Second")).isInstanceOf(IOException.class);
        assertThat(Files.readString(root.resolve("README.md"))).contains("Second");
        var recovered = json.readTree(manifest.toFile());
        assertThat(recovered.get("README.md")).isNotEqualTo(before.get("README.md"));
        assertThat(recovered.get("sales/pom.xml")).isEqualTo(before.get("sales/pom.xml"));
        assertThat(recovered.get(".gitignore")).isEqualTo(before.get(".gitignore"));
        assertThat(Files.readString(pom)).isEqualTo("hand edit");

        Files.delete(ignore);
        generate("Second");
        generate("Second");
        assertThat(output.getAll().lines().filter(line -> line.contains("Generated file was edited by hand")).toList())
                .singleElement().asString().contains("sales/pom.xml");
        assertThat(Files.readString(custom)).isEqualTo("keep this");
        assertThat(Files.readString(manifest)).doesNotContain("Notes.txt");
    }
}
