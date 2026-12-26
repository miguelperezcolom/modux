package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The Avro side of events: which format an event travels in, and the Avro schema of its payload,
 * from its model. Every field is optional ({@code ["null", T]}, default null) so adding a field
 * is a compatible change; dates travel as ISO strings, as they do in JSON.
 */
public final class AvroSchemas {

    public static final String JSON = "JSON";
    public static final String AVRO = "AVRO";

    private AvroSchemas() {
    }

    /** The format the event travels in: its own, else the project's default, else JSON. */
    public static String formatOf(DomainEventEntity event, ProjectEntity project) {
        if (event != null && event.serializationFormat() != null && !event.serializationFormat().isBlank()) {
            return event.serializationFormat().toUpperCase();
        }
        if (project != null && project.eventFormat() != null && !project.eventFormat().isBlank()) {
            return project.eventFormat().toUpperCase();
        }
        return JSON;
    }

    /** The Avro schema (as a JSON-ready map) of a record named {@code name} with the model's fields. */
    public static Map<String, Object> schemaOf(String name, String namespace, String modelId,
                                               Function<String, ModelEntity> models) {
        return record(name, namespace, models.apply(modelId), models, new HashSet<>());
    }

    private static Map<String, Object> record(String name, String namespace, ModelEntity model,
                                              Function<String, ModelEntity> models, Set<String> defined) {
        var schema = new LinkedHashMap<String, Object>();
        schema.put("type", "record");
        schema.put("name", typeName(name));
        if (namespace != null && !namespace.isBlank()) schema.put("namespace", namespace);
        defined.add(typeName(name));
        var fields = new ArrayList<Map<String, Object>>();
        for (var field : model == null || model.fields() == null ? List.<ModelFieldEntity>of() : model.fields()) {
            var f = new LinkedHashMap<String, Object>();
            f.put("name", field.name());
            f.put("type", List.of("null", typeOf(field, namespace, models, defined)));
            f.put("default", null);
            fields.add(f);
        }
        schema.put("fields", fields);
        return schema;
    }

    private static Object typeOf(ModelFieldEntity field, String namespace, Function<String, ModelEntity> models,
                                 Set<String> defined) {
        var type = field.type() == null ? "string" : field.type().name();
        if (field.modelId() != null && !field.modelId().isBlank()) {
            var nested = models.apply(field.modelId());
            if (nested != null) {
                var nestedName = typeName(nested.name());
                // a record is defined once; later uses name it
                Object item = defined.contains(nestedName) ? nestedName : record(nested.name(), namespace, nested, models, defined);
                return "array".equals(type) ? Map.of("type", "array", "items", item) : item;
            }
        }
        return switch (type) {
            case "integer" -> "int";
            case "number", "money" -> "double";
            case "bool" -> "boolean";
            case "array" -> Map.of("type", "array", "items", "string");
            default -> "string";   // text, dates (ISO), enums, json
        };
    }

    private static String typeName(String name) {
        var clean = name.replaceAll("[^A-Za-z0-9_]", "");
        if (clean.isEmpty()) return "Record";
        return Character.isDigit(clean.charAt(0)) ? "_" + clean : Character.toUpperCase(clean.charAt(0)) + clean.substring(1);
    }
}
