package io.mateu.modux.modeldrivengenerator.application.usecases.project.importopenapi;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Importing more of a spec into a gateway that exists adds to it: what use cases point at stays. */
class ReimportMergesOperationsTest {

    private static GatewayOperationEntity op(String id, String name, String path, Integer timeoutMs) {
        return new GatewayOperationEntity(id, name, "POST", path, null, null, timeoutMs, null, null, false, null, null, List.of());
    }

    @Test
    void aNarrowedImportAddsItsOperationsAndKeepsTheRestWithTheirIds() {
        var existing = List.of(op("id-crear", "postReservation", "/old", 5000), op("id-cancelar", "postCancelReservation", "/c", null));
        var imported = List.of(op("random-1", "postReservation", "/hotels/{h}/reservations", null), op("random-2", "putReservation", "/p", null));

        var merged = ImportOpenApiUseCase.mergeOperations(existing, imported, true);

        assertThat(merged).extracting(GatewayOperationEntity::name)
                .containsExactly("postReservation", "postCancelReservation", "putReservation");
        assertThat(merged.get(0).id()).isEqualTo("id-crear");
        assertThat(merged.get(0).path()).isEqualTo("/hotels/{h}/reservations");   // the spec's word
        assertThat(merged.get(0).timeoutMs()).isEqualTo(5000);                     // the user's setting
        assertThat(merged.get(1).id()).isEqualTo("id-cancelar");
    }

    @Test
    void aWholeSpecImportDropsWhatTheSpecNoLongerHas() {
        var existing = List.of(op("id-a", "a", "/a", null), op("id-b", "b", "/b", null));

        var merged = ImportOpenApiUseCase.mergeOperations(existing, List.of(op("x", "a", "/a", null)), false);

        assertThat(merged).extracting(GatewayOperationEntity::id).containsExactly("id-a");
    }
}
