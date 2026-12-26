package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GeneratedDependencies;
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
 * A generated project builds against released versions only, and the UI shell's design system is
 * the renderer it gets.
 *
 * <p>The poms pinned a Mateu beta and {@code io.mateu.workflow:shared:1.0-SNAPSHOT} (which only
 * resolved on a machine that had built EventConductor), and {@code designSystem} was read by the
 * documentation alone: every shell was drawn with Vaadin.
 */
@SpringBootTest
class GeneratedDependenciesTest {

    private static final Path STORE = Path.of("src/test/resources/examples/hotel-checkin-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void everyPomDependsOnReleasedVersionsAndTheShellOnItsDesignSystem(@TempDir Path tmp) throws Exception {
        var store = tmp.resolve("store.yaml");
        Files.writeString(store, Files.readString(STORE).replace("""
                  title: "Hotel Checkin"
                  serviceIds:
                  - "hotel-svc"
                """, """
                  title: "Hotel Checkin"
                  designSystem: "ORACLE_REDWOOD"
                  density: "COMPACT"
                  serviceIds:
                  - "hotel-svc"
                """));
        assertThat(Files.readString(store)).contains("designSystem: \"ORACLE_REDWOOD\"");
        repository.loadFrom(store.toString());
        var output = tmp.resolve("out");

        generateCode.handle(new GenerateCodeCommand("hotel-checkin", output.toString(), null, true));

        try (Stream<Path> walk = Files.walk(output)) {
            var poms = walk.filter(p -> p.getFileName().toString().equals("pom.xml")).toList();
            assertThat(poms).isNotEmpty();
            for (var pom : poms) {
                var text = Files.readString(pom);
                assertThat(text).as(pom.toString()).doesNotContain("beta", "1.0-SNAPSHOT", "mateu-vaadin");
                if (text.contains("<groupId>io.mateu</groupId>")) {
                    assertThat(text).as(pom.toString()).contains("<version>" + GeneratedDependencies.MATEU_VERSION + "</version>");
                }
            }
        }
        var modulePom = Files.readString(output.resolve("hotel/frontoffice/pom.xml"));
        assertThat(modulePom).contains("<artifactId>mateu-redwood</artifactId>",
                "<artifactId>shared</artifactId>\n            <version>" + GeneratedDependencies.EVENTCONDUCTOR_VERSION + "</version>");

        var shellPom = read(output, "pom.xml", "hotelshell");
        assertThat(shellPom).contains("<artifactId>mateu-redwood</artifactId>");
        assertThat(read(output, "HotelShellHome.java", "hotelshell")).contains("@App(density = Density.COMPACT)");
    }

    @Test
    void eachDesignSystemIsAMateuRenderer() {
        assertThat(GeneratedDependencies.rendererFor("ORACLE_REDWOOD")).isEqualTo("mateu-redwood");
        assertThat(GeneratedDependencies.rendererFor("SALESFORCE_SLDS")).isEqualTo("mateu-slds");
        assertThat(GeneratedDependencies.rendererFor("SAP_FIORI")).isEqualTo("mateu-ui5");
        assertThat(GeneratedDependencies.rendererFor("SAP_UI5")).isEqualTo("mateu-ui5");
        assertThat(GeneratedDependencies.rendererFor("GITHUB_PRIMER")).isEqualTo("mateu-primer");
        assertThat(GeneratedDependencies.rendererFor("VAADIN")).isEqualTo("mateu-vaadin");
        assertThat(GeneratedDependencies.rendererFor(null)).isEqualTo("mateu-vaadin");
        // no Mateu renderer: the default one, and the lint-free fallback is reported as such
        assertThat(GeneratedDependencies.rendererFor("RED_HAT")).isEqualTo("mateu-vaadin");
        assertThat(GeneratedDependencies.hasRenderer("RED_HAT")).isFalse();
        assertThat(GeneratedDependencies.hasRenderer("ORACLE_REDWOOD")).isTrue();
    }

    private static String read(Path output, String fileName, String under) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().toLowerCase().contains(under))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated under " + under));
            return Files.readString(file);
        }
    }
}
