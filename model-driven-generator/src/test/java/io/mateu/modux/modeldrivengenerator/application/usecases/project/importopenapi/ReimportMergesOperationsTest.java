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

    @Test
    void aSharedModelKeepsTheFieldsOfTheOtherSpec() {
        // a PMS's companyType: crm has longAccountName, rsv does not — importing rsv must not drop it
        var field = (java.util.function.BiFunction<String, String, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity>)
                (id, name) -> new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity(id, name, true,
                        io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType.string, null, false, null, List.of());
        var fromCrm = new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity("m-company", "companyType",
                List.of(field.apply("c1", "companyName"), field.apply("c2", "longAccountName")), List.of(), "p");
        var fromRsv = new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity("m-company", "companyType",
                List.of(field.apply("r1", "companyName"), field.apply("r2", "iATAInfo")), List.of(), null);

        var merged = ImportOpenApiUseCase.mergeModel(fromCrm, fromRsv);

        assertThat(merged.fields()).extracting(f -> f.name()).containsExactly("companyName", "iATAInfo", "longAccountName");
        assertThat(merged.projectId()).isEqualTo("p");
    }
}
