package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.importopenapi.ImportOpenApiCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.importopenapi.ImportOpenApiUseCase;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.gateway.vo.GatewayId;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.GatewayFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.GranularYamlStorageFormat;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.MonolithicYamlStorageFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GatewayPolicyTest {
    @Test
    void policySurvivesOpenApiReimportAndAggregateSave(@TempDir Path temp) throws Exception {
        var root = temp.resolve("modux");
        Files.createDirectories(root.resolve("gateways"));
        Files.writeString(root.resolve("gateways/gw.yaml"), """
                id: gw
                name: Booking
                integrationPolicy:
                  integrationId: booking.search
                  source: CRS
                  target: PMS
                  owner: Support
                  version: v1
                  sloMs: 200
                  runbook: OPS/Booking
                """);
        var spec = Files.writeString(temp.resolve("openapi.yaml"), """
                openapi: 3.0.0
                info: { title: Booking, version: 1.0.0 }
                paths:
                  /bookings:
                    get:
                      operationId: findBookings
                      responses:
                        '200': { description: OK }
                """);
        var store = new CommonFileRepository(new MonolithicYamlStorageFormat(), new GranularYamlStorageFormat(),
                new ModelJsonSchemaGenerator());
        store.loadFrom(root.toString());
        new ImportOpenApiUseCase(store).handle(new ImportOpenApiCommand(null, spec.toString()));
        store.reload();
        var repository = new GatewayFileRepository(store);
        var gateway = repository.findById(new GatewayId("gw")).orElseThrow();
        assertEquals(1, gateway.getOperations().size());
        repository.save(gateway);
        store.reload();
        assertEquals(new IntegrationPolicyEntity("booking.search", "CRS", "PMS", "v1", 200, "Support", "OPS/Booking"),
                store.findById("gw", GatewayEntity.class).orElseThrow().integrationPolicy());
    }
}
