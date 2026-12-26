package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The unit test generated for a use case whose step is an {@code ApplyModelMapping} gets the mapper:
 * the real one, spied (a bare mock would map to null and the use case would fail reading it), built
 * with a pass-through custom part when the mapping has one. Before, the mapper was injected as null
 * and {@code mvn test} of a hello world failed with an NPE.
 */
@SpringBootTest
class HelloMappingUseCaseTestGenerationTest {

    private static final Path MODEL = Path.of("src", "test", "resources", "examples", "hello-mapping-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theGeneratedTestBuildsTheRealMapper(boolean hasCustomPart, @TempDir Path tmp) throws Exception {
        var output = generate(hasCustomPart, tmp);

        var test = read(output, "SaludarUseCaseTest.java");
        assertThat(test).contains("@org.mockito.Spy");
        assertThat(test.replaceAll("\\s+", " ").replace("( ", "(")).contains(hasCustomPart
                ? "saludarASaludoMapper = new com.ejemplo.hola.saludos.application.mappers.SaludarASaludoMapper((source, mapped) -> mapped);"
                : "saludarASaludoMapper = new com.ejemplo.hola.saludos.application.mappers.SaludarASaludoMapper();");
    }

    /** The generated project's own {@code mvn install} (its unit tests included) passes, with and without the custom part. */
    @Tag("e2e")
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theGeneratedUnitTestsPass(boolean hasCustomPart, @TempDir Path tmp) throws Exception {
        var output = generate(hasCustomPart, tmp);
        var project = output.resolve("hola");
        var mvnw = project.resolve("mvnw");
        var cmd = Files.exists(mvnw) ? mvnw.toString() : "mvn";
        var process = new ProcessBuilder(cmd, "-q", "install").directory(project.toFile())
                .redirectErrorStream(true).inheritIO().start();
        assertThat(process.waitFor()).as("mvn install (with the generated tests) of the hello world").isZero();
    }

    private Path generate(boolean hasCustomPart, Path tmp) throws Exception {
        var model = tmp.resolve("hello-store.yaml");
        Files.writeString(model, Files.readString(MODEL)
                .replace("hasCustomPart: false", "hasCustomPart: " + hasCustomPart));
        repository.loadFrom(model.toAbsolutePath().toString());
        var output = tmp.resolve("out");
        generateCode.handle(new GenerateCodeCommand("hola", output.toString(), null, false));
        return output;
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            return Files.readString(walk.filter(p -> p.getFileName().toString().equals(fileName)).findFirst()
                    .orElseThrow(() -> new AssertionError(fileName + " was not generated")));
        }
    }
}
