package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.grpc;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The gRPC projection: one service per module, an rpc per exposedAsGrpc use case, messages from the models. */
class GrpcContractsTest {

    private static ModelFieldEntity field(String name, FieldDataType type, String modelId) {
        return new ModelFieldEntity("f-" + name, name, modelId == null, type, modelId, false, null, List.of());
    }

    private static final Map<String, ModelEntity> MODELS = Map.of(
            "m-in", new ModelEntity("m-in", "Alta", List.of(
                    field("localizador", FieldDataType.string, null),
                    field("noches", FieldDataType.integer, null),
                    field("huespedes", FieldDataType.array, "m-huesped")), List.of(), null),
            "m-huesped", new ModelEntity("m-huesped", "Huesped", List.of(field("nombre", FieldDataType.string, null)), List.of(), null),
            "m-out", new ModelEntity("m-out", "Resultado", List.of(field("id", FieldDataType.string, null)), List.of(), null));

    @Test
    void oneRpcPerUseCaseWithMessagesFromItsModels() {
        var alta = UseCaseEntity.builder().id("uc-alta").name("Alta reserva").exposedAsGrpc(true)
                .grpcServiceName("reservas api").grpcMethodName("crear").inputModelId("m-in").outputModelId("m-out").build();
        var anular = UseCaseEntity.builder().id("uc-anular").name("Anular").exposedAsGrpc(true).inputModelId("m-out").build();

        var contract = GrpcContracts.of("Reservas", "com.acme", "reservas", List.of(alta, anular),
                n -> n.replace(" ", ""), MODELS::get);

        assertThat(contract.serviceName()).isEqualTo("ReservasApi");
        assertThat(contract.proto())
                .contains("package com.acme.reservas;")
                .contains("option java_package = \"com.acme.reservas.infra.in.grpc.proto\";")
                .contains("rpc Crear (AltareservaRequest) returns (AltareservaReply);")
                .contains("rpc Anular (AnularRequest) returns (AnularReply);")
                .contains("optional int32 noches = 2;")
                .contains("repeated Huesped huespedes = 3;")
                .contains("message Huesped {\n  optional string nombre = 1;\n}")
                .contains("message AnularReply {\n}");
        assertThat(contract.rpcs()).extracting(GrpcContracts.Rpc::hasOutput).containsExactly(true, false);
    }

    @Test
    void withoutAServiceNameTheModuleNamesIt() {
        var uc = UseCaseEntity.builder().id("uc").name("Ping").exposedAsGrpc(true).build();
        assertThat(GrpcContracts.of("check in", "com.acme", "checkin", List.of(uc), n -> n, MODELS::get).serviceName())
                .isEqualTo("CheckInService");
    }
}
