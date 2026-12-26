package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.EventFormatRules;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Events as Avro: the format (project default, per-event override), the schema from the model, the lint. */
class AvroEventsTest {

    private static ModelFieldEntity field(String id, String name, FieldDataType type) {
        return new ModelFieldEntity(id, name, true, type, null, false, null, List.of());
    }

    private static final ModelEntity CREADA = new ModelEntity("model-creada", "ReservaCreada", List.of(
            field("f-loc", "localizador", FieldDataType.string),
            field("f-noches", "noches", FieldDataType.integer)), List.of(), null);

    private static DomainEventEntity event(String format) {
        return new DomainEventEntity("ev-creada", "ReservaCreada", "model-creada", true, null, "t", null, null,
                format, null, false, null, null, null, null, false, null);
    }

    private static final ProjectEntity AVRO_PROJECT = ProjectEntity.builder().id("p").name("P").eventFormat("AVRO").build();

    @Test
    void theProjectSaysTheDefaultAndAnEventMayOverrideIt() {
        assertThat(AvroSchemas.formatOf(event(null), AVRO_PROJECT)).isEqualTo("AVRO");
        assertThat(AvroSchemas.formatOf(event("JSON"), AVRO_PROJECT)).isEqualTo("JSON");
        assertThat(AvroSchemas.formatOf(event(null), ProjectEntity.builder().id("p").build())).isEqualTo("JSON");
    }

    @Test
    void theSchemaIsARecordOfOptionalFields() throws Exception {
        var schema = new org.apache.avro.Schema.Parser().parse(new ObjectMapper().writeValueAsString(
                AvroSchemas.schemaOf("ReservaCreada", "com.acme.events", "model-creada", id -> CREADA)));

        assertThat(schema.getFullName()).isEqualTo("com.acme.events.ReservaCreada");
        assertThat(schema.getField("noches").schema().getTypes()).extracting(org.apache.avro.Schema::getType)
                .containsExactly(org.apache.avro.Schema.Type.NULL, org.apache.avro.Schema.Type.INT);
    }

    @Test
    void anAvroEventAWorkflowListensToIsAnError() {
        var workflow = WorkflowEntity.builder().id("wf").name("W").triggerEvent("ReservaCreada").build();
        var findings = EventFormatRules.check(new ArrayList<>(List.of(AVRO_PROJECT, CREADA, event(null), workflow)), null);

        assertThat(findings).anyMatch(f -> f.ruleId().equals("event-format") && f.message().contains("EventConductor reads JSON"));
    }

    @Test
    void changingAFieldTypeBreaksCompatibilityWithTheReleasedSchema(@TempDir Path modelDir) throws Exception {
        var released = new ObjectMapper().writeValueAsString(AvroSchemas.schemaOf("ReservaCreada", "com.acme.events", "model-creada", id -> CREADA));
        Files.createDirectories(modelDir.resolve("schemas/avro"));
        Files.writeString(modelDir.resolve("schemas/avro/ReservaCreada.avsc"), released);

        // adding an optional field is compatible
        var grown = new ModelEntity("model-creada", "ReservaCreada", List.of(CREADA.fields().get(0), CREADA.fields().get(1),
                field("f-email", "email", FieldDataType.string)), List.of(), null);
        assertThat(EventFormatRules.check(new ArrayList<>(List.of(AVRO_PROJECT, grown, event(null))), modelDir)).isEmpty();

        // noches: int → string is not
        var changed = new ModelEntity("model-creada", "ReservaCreada", List.of(CREADA.fields().get(0),
                field("f-noches", "noches", FieldDataType.string)), List.of(), null);
        assertThat(EventFormatRules.check(new ArrayList<>(List.of(AVRO_PROJECT, changed, event(null))), modelDir))
                .anyMatch(f -> f.ruleId().equals("avro-compatibility"));
    }
}
