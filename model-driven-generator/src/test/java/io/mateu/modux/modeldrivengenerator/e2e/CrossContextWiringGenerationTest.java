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
 * A designed page of one context whose button runs another context's use case: the page imports
 * that use case's classes, so its module must depend on the other module — or it does not compile.
 * A use case another service packages cannot be imported at all: the button stays unwired.
 */
@SpringBootTest
class CrossContextWiringGenerationTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @Autowired io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService lint;

    @Test
    void thePageModuleDependsOnTheModuleOfTheUseCaseItRuns(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, """
                projects:
                - id: p
                  name: Hotel
                  packageName: com.acme.hotel
                  outputPath: %s
                  serviceIds: [svc, svc2]
                services:
                - {id: svc, name: recepcion, port: 8082, moduleIds: [mod-a, mod-b]}
                - {id: svc2, name: facturacion, port: 8083, moduleIds: [mod-c]}
                boundedContexts:
                - {id: bc-a, name: Llegadas, aggregateIds: [agg], useCaseIds: [uc-a]}
                - {id: bc-b, name: Limpieza, useCaseIds: [uc-b]}
                - {id: bc-c, name: Facturas, useCaseIds: [uc-c]}
                modules:
                - {id: mod-a, name: Llegadas, boundedContextId: bc-a, main: true}
                - {id: mod-b, name: Limpieza, boundedContextId: bc-b}
                - {id: mod-c, name: Facturas, boundedContextId: bc-c, main: true}
                models:
                - id: m-hab
                  name: Habitacion
                  fields:
                  - {id: f1, name: numero, basicType: true, type: string}
                aggregates:
                - {id: agg, name: Llegada, modelId: m-hab}
                useCases:
                - {id: uc-a, name: RegistrarLlegada, exposedAsRest: true, inputModelId: m-hab}
                - {id: uc-b, name: PedirLimpieza, exposedAsRest: true, inputModelId: m-hab}
                - {id: uc-c, name: Facturar, exposedAsRest: true, inputModelId: m-hab}
                pages:
                - id: pg
                  name: Recepcion
                  aggregateId: agg
                  content:
                  - {id: n1, kind: button, label: Limpieza, useCaseId: uc-b}
                  - {id: n2, kind: button, label: Facturar, useCaseId: uc-c}
                """.formatted(output));
        repository.loadFrom(model.toString());

        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));

        var llegadasPom = Files.readString(output.resolve("recepcion/llegadas/pom.xml"));
        assertThat(llegadasPom).contains("<artifactId>limpieza</artifactId>");
        assertThat(llegadasPom).doesNotContain("<artifactId>facturas</artifactId>");
        String page;
        try (Stream<Path> walk = Files.walk(output)) {
            page = Files.readString(walk.filter(p -> p.toString().contains("/llegadas/src/main/") && p.getFileName().toString().startsWith("Recepcion") && p.toString().endsWith(".java")).findFirst().orElseThrow());
        }
        assertThat(page).contains("import com.acme.hotel.limpieza.application.usecases.pedirlimpieza.PedirLimpiezaUseCase;");
        assertThat(page).doesNotContain("facturas.application");
        assertThat(lint.lint()).anyMatch(f -> f.ruleId().equals("cross-service-wiring") && f.message().contains("Facturar"));
    }
}
