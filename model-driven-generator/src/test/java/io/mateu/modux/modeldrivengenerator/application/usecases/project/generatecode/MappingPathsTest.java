package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.MappingTransform;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingExpressionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingRuleEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.MappingTransformsTest.field;
import static io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.MappingTransformsTest.rec;
import static org.assertj.core.api.Assertions.assertThat;

/** Mapping rules that read and write through nested models — the shape of real APIs (a hotel PMS). */
class MappingPathsTest {

    static ModelFieldEntity nested(String id, String name, String modelId, boolean list) {
        return rec(ModelFieldEntity.class, Map.of("id", id, "name", name, "basicType", false,
                "type", list ? FieldDataType.array : FieldDataType.string, "modelId", modelId));
    }

    static ModelEntity model(String id, String name, ModelFieldEntity... fields) {
        return rec(ModelEntity.class, Map.of("id", id, "name", name, "fields", List.of(fields)));
    }

    // canonical (flat) → PMS-like (nested): {reservations: [{roomStay: {arrivalDate, roomType}, comment}]}
    final ModelEntity reserva = model("reserva", "Reserva",
            field("r-loc", "localizador", FieldDataType.string),
            field("r-in", "entrada", FieldDataType.date),
            field("r-hab", "habitacion", FieldDataType.string));
    final ModelEntity stay = model("stay", "RoomStay",
            field("s-arr", "arrivalDate", FieldDataType.date),
            field("s-rt", "roomType", FieldDataType.string));
    final ModelEntity res = model("res", "Reservation",
            nested("x-stay", "roomStay", "stay", false),
            field("x-ref", "externalReference", FieldDataType.string));
    final ModelEntity body = model("body", "CreateReservation",
            nested("b-res", "reservations", "res", true));
    final Map<String, ModelEntity> models = Map.of("reserva", reserva, "stay", stay, "res", res, "body", body);
    final Map<String, String> types = Map.of("stay", "dto.RoomStay", "res", "dto.Reservation", "body", "dto.CreateReservation");

    @Test
    void aNestedTargetIsBuiltAsATreeOfRecordsAndAListOfOne() {
        var mapping = rec(ModelMappingEntity.class, Map.of("id", "mm", "name", "ReservaAPms",
                "sourceModelId", "reserva", "targetModelId", "body", "rules", List.of(
                        new ModelMappingRuleEntity("r1", "r-in", null, null, null, "reservations[].roomStay.arrivalDate"),
                        new ModelMappingRuleEntity("r2", "r-hab", null, List.of(new ModelMappingExpressionEntity("x", null, null,
                                MappingTransform.LOOKUP, "DBL=DBLK")), null, "reservations[].roomStay.roomType"),
                        new ModelMappingRuleEntity("r3", "r-loc", null, null, null, "reservations[].externalReference"))));

        var assignments = GenerateCodeUseCase.mapperAssignments(mapping, reserva, body, models, types);

        assertThat(assignments).hasSize(1);
        assertThat(assignments.get(0)).startsWith("java.util.List.of(new dto.Reservation(new dto.RoomStay(source.entrada(), ")
                .contains("case \"DBL\" -> \"DBLK\"")
                .endsWith("), source.localizador()))");
    }

    @Test
    void aNestedSourceIsReadWithoutFailingOnAMissingStep() {
        assertThat(MappingPaths.read("source", "reservations[].roomStay.arrivalDate")).isEqualTo(
                "java.util.Optional.ofNullable(source).map(v -> v.reservations()).filter(l -> !l.isEmpty()).map(l -> l.get(0))"
                        + ".map(v -> v.roomStay()).map(v -> v.arrivalDate()).orElse(null)");
        assertThat(MappingPaths.read("source", "localizador")).isEqualTo("source.localizador()");

        var mapping = rec(ModelMappingEntity.class, Map.of("id", "mm", "name", "PmsAReserva",
                "sourceModelId", "body", "targetModelId", "reserva", "rules", List.of(
                        new ModelMappingRuleEntity("r1", null, "r-loc", null, "reservations[].externalReference", null))));
        var assignments = GenerateCodeUseCase.mapperAssignments(mapping, body, reserva, models, types);
        assertThat(assignments.get(0)).contains("map(v -> v.externalReference())");
    }

    @Test
    void aPathThatDoesNotExistIsSaid() {
        assertThat(MappingPaths.resolve(body, "reservations[].roomStay.arrivalDate", models).error()).isNull();
        assertThat(MappingPaths.resolve(body, "reservations[].roomStay.salida", models).error()).contains("'salida' is not a field of RoomStay");
        assertThat(MappingPaths.resolve(body, "reservations[].externalReference.x", models).error()).contains("plain value");
    }
}
