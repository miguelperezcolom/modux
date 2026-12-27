package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.ModelFieldValidationType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldValidationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseScenarioEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScenarioFactEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ScenarioExampleTest {
    private static ModelFieldEntity field(FieldDataType type, ModelFieldValidationType validation) {
        return new ModelFieldEntity("f", "value", true, type, null, false, null,
                List.of(new ModelFieldValidationEntity("v", validation, null)));
    }

    private static Map<String, Object> mapping(boolean custom) {
        return Map.of("steps", List.of(Map.of("type", "ApplyModelMapping",
                "mapper", Map.of("mapperClass", "Copy", "hasCustomPart", custom))), "resultArgs", List.of("value"));
    }

    @Test
    void incompleteOrCustomExamplesNeedADeveloper() {
        var fields = List.of(field(FieldDataType.bool, ModelFieldValidationType.NotNull));
        var answer = Map.of("value", "true");
        for (var input : List.of(Map.<String, String>of(), Map.of("other", "true"), Map.of("value", "maybe"))) {
            var example = new UseCaseScenarioEntity("s", "S", null, null, input, null, answer, null);
            assertThat(ScenarioExample.of(example, mapping(false), fields, fields)).isEmpty();
        }
        var scenario = new UseCaseScenarioEntity("s", "S", null, null, answer, null, answer, null);
        assertThat(ScenarioExample.of(scenario, mapping(true), fields, fields)).isEmpty();
        assertThat(ScenarioExample.of(scenario, mapping(false), fields, fields)).isPresent();
        var more = new UseCaseScenarioEntity("s", "S", "And notify the buyer", null, answer, null, answer, null);
        assertThat(ScenarioExample.of(more, mapping(false), fields, fields)).isEmpty();
    }

    @Test
    void onlyOneDirectEventWithKnownFieldsCanBeCaptured() {
        var fields = List.of(field(FieldDataType.string, ModelFieldValidationType.NotNull));
        var input = Map.of("value", "Ana");
        var fact = new ScenarioFactEntity("sent", null, null, input);
        var scenario = new UseCaseScenarioEntity("s", "S", null, null, input, List.of(fact), null, null);
        var step = new java.util.HashMap<String, Object>();
        step.put("type", "PublishDomainEvent");
        step.put("domainEvent", Map.of("id", "sent", "className", "NoticeSent"));
        step.put("topic", "notices.sent");
        Map<String, Object> useCase = Map.of("needsStreamBridge", true, "steps", List.of(step));
        assertThat(ScenarioExample.of(scenario, useCase, fields, List.of(), id -> fields).orElseThrow())
                .containsEntry("event", "NoticeSent").containsEntry("topic", "notices.sent");
        for (var facts : List.of(List.of(fact, fact), List.of(new ScenarioFactEntity("other", null, null, input)),
                List.of(new ScenarioFactEntity("sent", null, null, Map.of("typo", "Ana"))))) {
            var unsupported = new UseCaseScenarioEntity("s", "S", null, null, input, facts, null, null);
            assertThat(ScenarioExample.of(unsupported, useCase, fields, List.of(), id -> fields)).isEmpty();
        }
        for (var key : List.of("onlyIf", "integrationClass")) {
            step.put(key, "custom");
            assertThat(ScenarioExample.of(scenario, useCase, fields, List.of(), id -> fields)).isEmpty();
            step.remove(key);
        }
    }

    @Test
    void numericExamplesAreQuotedData() {
        var fields = List.of(field(FieldDataType.number, ModelFieldValidationType.NotNull));
        var scenario = new UseCaseScenarioEntity("s", "S", null, null, Map.of("value", "1.00"), null, Map.of("value", "1"), null);
        assertThat(ScenarioExample.of(scenario, mapping(false), fields, fields).orElseThrow())
                .containsEntry("arguments", List.of("new java.math.BigDecimal(\"1.00\")"));
    }

    @Test
    void requiredTextKeepsTheDistinctionBetweenNullEmptyAndBlank() {
        for (var type : List.of(ModelFieldValidationType.NotNull, ModelFieldValidationType.NotEmpty, ModelFieldValidationType.NotBlank)) {
            var rule = FieldConstraints.rules(field(FieldDataType.string, type), "string").getFirst();
            assertThat(rule.holds().test(null)).isFalse();
            assertThat(rule.holds().test("")).isEqualTo(type == ModelFieldValidationType.NotNull);
            assertThat(rule.holds().test(" ")).isEqualTo(type != ModelFieldValidationType.NotBlank);
            assertThat(rule.holds().test("ABC")).isTrue();
        }
    }
}
