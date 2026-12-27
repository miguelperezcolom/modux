package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseScenarioEntity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** A complete example the generator can run without inventing fixtures or stubbing a result. */
final class ScenarioExample {

    private ScenarioExample() {}

    static Optional<Map<String, Object>> of(UseCaseScenarioEntity scenario, Map<String, Object> useCase,
                                            List<ModelFieldEntity> input, List<ModelFieldEntity> output) {
        if (scenario.text() != null && !scenario.text().isBlank()
                || !scenario.given().isEmpty() || !scenario.then().isEmpty()
                || input.isEmpty() || scenario.when().isEmpty() || scenario.result().isEmpty()) return Optional.empty();
        if (!(useCase.get("steps") instanceof List<?> steps) || steps.isEmpty()
                || Boolean.TRUE.equals(useCase.get("usesSequences")) || Boolean.TRUE.equals(useCase.get("usesCurrentUser"))
                || Boolean.TRUE.equals(useCase.get("needsStreamBridge")) || !useCase.containsKey("resultArgs")) return Optional.empty();
        var mappers = new LinkedHashSet<String>();
        for (var raw : steps) {
            if (!(raw instanceof Map<?, ?> step) || !"ApplyModelMapping".equals(String.valueOf(step.get("type")))
                    || !(step.get("mapper") instanceof Map<?, ?> mapper)
                    || Boolean.TRUE.equals(mapper.get("hasCustomPart"))
                    || !(mapper.get("mapperClass") instanceof String name)) return Optional.empty();
            mappers.add(name);
        }
        // Never drop a misspelled field or a nested path and still claim the example passed.
        if (!names(input).containsAll(scenario.when().keySet())
                || !names(output).containsAll(scenario.result().keySet())) return Optional.empty();

        var arguments = new ArrayList<String>();
        var assertions = new ArrayList<Map<String, String>>();
        for (var field : input) {
            if (!scalar(field) || field.systemValue() != null && !field.systemValue().isBlank()) return Optional.empty();
            if (!scenario.when().containsKey(field.name())) {
                if (FieldConstraints.required(field)) return Optional.empty();
                arguments.add("null");
            } else {
                var value = literal(field, scenario.when().get(field.name()));
                if (value == null) return Optional.empty();
                arguments.add(value);
            }
        }
        for (var field : output) {
            if (!scenario.result().containsKey(field.name())) continue;
            var expected = literal(field, scenario.result().get(field.name()));
            if (expected == null) return Optional.empty();
            assertions.add(Map.of("field", field.name(), "expected", expected, "type", field.type().name()));
        }
        return Optional.of(Map.of("arguments", arguments, "assertions", assertions, "mappers", mappers));
    }

    private static Set<String> names(List<ModelFieldEntity> fields) {
        return fields.stream().map(ModelFieldEntity::name).collect(Collectors.toSet());
    }

    private static boolean scalar(ModelFieldEntity field) {
        return field.basicType() && field.type() != null && !field.isEnum() && !Boolean.TRUE.equals(field.collection())
                && field.type() != io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType.array;
    }

    /** Values always enter the source as quoted data. Invalid scalar examples fail when the test runs. */
    private static String literal(ModelFieldEntity field, String value) {
        if (!scalar(field) || value == null) return null;
        var quoted = TemplateEscapes.javaStringLiteral(value);
        return switch (field.type()) {
            case string -> quoted;
            case integer -> "Integer.valueOf(" + quoted + ")";
            case number, money -> "new java.math.BigDecimal(" + quoted + ")";
            case date -> "java.time.LocalDate.parse(" + quoted + ")";
            case time -> "java.time.LocalTime.parse(" + quoted + ")";
            case dateTime -> "java.time.LocalDateTime.parse(" + quoted + ")";
            case bool -> "true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)
                    ? "Boolean.valueOf(" + quoted + ")" : null;
            default -> null;
        };
    }
}
