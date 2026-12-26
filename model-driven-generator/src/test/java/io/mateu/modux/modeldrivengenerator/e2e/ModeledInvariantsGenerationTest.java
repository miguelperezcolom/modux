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

/** Option A: an invariant written as a comparison is checked by the generated aggregate, no hook needed. */
@SpringBootTest
class ModeledInvariantsGenerationTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void comparisonsAreCheckedByTheAggregateProseStaysForTheHook(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, """
                projects:
                - {id: p, name: Hotel, packageName: com.acme.hotel, outputPath: %s, serviceIds: [svc]}
                services:
                - {id: svc, name: reservas, port: 8082, moduleIds: [mod]}
                boundedContexts:
                - {id: bc, name: Reservas, aggregateIds: [agg]}
                modules:
                - {id: mod, name: Reservas, boundedContextId: bc, main: true}
                models:
                - id: m
                  name: Reserva
                  fields:
                  - {id: f1, name: entrada, basicType: true, type: date}
                  - {id: f2, name: salida, basicType: true, type: date}
                  - {id: f3, name: adultos, basicType: true, type: integer}
                aggregates:
                - id: agg
                  name: Reserva
                  modelId: m
                  operations:
                  - {id: op1, name: ampliar, type: CUSTOM, preconditions: "adultos < 4, the hotel has rooms", intent: "Añade un adulto"}
                  invariants:
                  - id: inv
                    name: Fechas
                    conditions:
                    - {id: c1, expression: "salida > entrada", errorMessage: "La salida es posterior a la entrada"}
                    - {id: c2, expression: "adultos >= 1"}
                    - {id: c3, expression: "the room fits everyone"}
                """.formatted(output));
        repository.loadFrom(model.toString());

        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));

        String aggregate;
        try (Stream<Path> walk = Files.walk(output)) {
            aggregate = Files.readString(walk.filter(p -> p.toString().endsWith("/domain/aggregates/reserva/Reserva.java")).findFirst().orElseThrow());
        }
        var code = aggregate.replaceAll("\\s+", "");   // the generated code is formatted
        assertThat(code).contains(
                "if(!((this.salida==null||this.entrada==null||this.salida.compareTo(this.entrada)>0))){throwcom.acme.hotel.application.BusinessRuleException.invalid(\"Lasalidaesposterioralaentrada\");}",
                "BusinessRuleException.invalid(\"Fechas:adultos>=1\")");
        assertThat(aggregate).contains("The rest of the business invariants are enforced via the ReservaInvariants hook");
        assertThat(code).doesNotContain("theroomfitseveryone\")");
        // an operation's preconditions: the comparison is a guard (409), the prose stays a TODO
        assertThat(code).contains(
                "if(!((this.adultos==null||this.adultos.compareTo(Integer.valueOf(4))<0))){throwcom.acme.hotel.application.BusinessRuleException.conflict(\"ampliar:adultos<4\");}");
        assertThat(aggregate).contains("// TODO precondition: the hotel has rooms");
    }
}
