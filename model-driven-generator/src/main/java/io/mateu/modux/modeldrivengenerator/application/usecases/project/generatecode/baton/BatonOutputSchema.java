package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.baton;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.FieldConstraints;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** A closed and finite Draft 2020-12 response contract for Baton's own validator. */
public final class BatonOutputSchema {
    private final Function<String, ModelEntity> models;
    private final Set<String> ancestors = new HashSet<>();
    private int remainingFields = 128;
    private int remainingValues = 1024;

    private BatonOutputSchema(Function<String, ModelEntity> models) {
        this.models = models;
    }

    public static Map<String, Object> of(ModelEntity model, Function<String, ModelEntity> models) {
        return new BatonOutputSchema(models).object(model, 1);
    }

    private Map<String, Object> object(ModelEntity model, int copies) {
        if (model == null) throw invalid("unknown output model");
        if (ancestors.size() >= 6 || !ancestors.add(model.id())) throw invalid("recursive or excessively deep output");
        if (model.fields() == null || model.fields().isEmpty()) throw invalid("empty output model");
        if (!model.mixinModelIds().isEmpty()) throw invalid("use explicit output fields instead of mixins");
        var properties = new LinkedHashMap<String, Object>();
        for (var field : model.fields()) {
            if (--remainingFields < 0) throw invalid("more than 128 properties");
            if (field == null || field.name() == null || !field.name().matches("[A-Za-z_][A-Za-z_0-9]{0,63}")) {
                throw invalid("output field names must be simple identifiers");
            }
            if (properties.containsKey(field.name())) throw invalid("duplicate output field " + field.name());
            properties.put(field.name(), property(field, copies));
        }
        ancestors.remove(model.id());
        var schema = new LinkedHashMap<String, Object>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("required", new ArrayList<>(properties.keySet()));
        schema.put("properties", properties);
        return schema;
    }

    private Map<String, Object> property(ModelFieldEntity field, int copies) {
        if (field.isEnum() || present(field.enumId()) || present(field.entityId()) || present(field.valueObjectId())) {
            throw invalid("use an explicit scalar or nested output model for " + field.name());
        }
        String type = field.type() == null ? "string" : field.type().name();
        boolean array = Boolean.TRUE.equals(field.collection()) || "array".equals(type);
        var maximum = FieldConstraints.maxLength(field);
        if (maximum != null && maximum < 0) throw invalid("negative size on " + field.name());
        int count = array ? Math.min(32, maximum == null ? 32 : maximum) : 1;
        int expanded = copies * Math.max(count, 1);
        if (expanded > remainingValues) throw invalid("more than 1024 expanded scalar values");
        Map<String, Object> item;
        if (present(field.modelId())) {
            item = object(models.apply(field.modelId()), expanded);
        } else {
            remainingValues -= expanded;
            item = switch (type) {
                case "integer" -> bounds("integer", Integer.MIN_VALUE, Integer.MAX_VALUE);
                case "number", "money" -> bounds("number", -9007199254740991L, 9007199254740991L);
                case "bool" -> Map.of("type", "boolean");
                case "array", "string", "date", "dateTime", "time", "status" -> {
                    var text = new LinkedHashMap<String, Object>();
                    text.put("type", "string");
                    text.put("maxLength", array || maximum == null ? 4096 : Math.min(4096, maximum));
                    yield text;
                }
                default -> throw invalid("unsupported output type " + type);
            };
        }
        if (!array) return item;
        var list = new LinkedHashMap<String, Object>();
        list.put("type", "array");
        list.put("maxItems", count);
        list.put("items", item);
        return list;
    }

    private static Map<String, Object> bounds(String type, long min, long max) {
        var property = new LinkedHashMap<String, Object>();
        property.put("type", type);
        property.put("minimum", min);
        property.put("maximum", max);
        return property;
    }

    /** Only text and booleans can select an agent branch. */
    public static String choiceType(ModelFieldEntity field) {
        if (present(field.modelId()) || Boolean.TRUE.equals(field.collection())) return null;
        return switch (field.type() == null ? "string" : field.type().name()) {
            case "bool" -> "boolean";
            case "string", "status" -> "string";
            default -> null;
        };
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException("Invalid agent output schema: " + reason);
    }
}
