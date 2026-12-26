package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * What a use case must do in one concrete case. In plain words ({@code text}: «With the name Ana, it
 * answers ¡Hola, Ana!»), naming the elements it talks about ({@code given}, {@code when},
 * {@code then}, {@code result}), or both. It becomes a pending test in the developer-owned module,
 * red until somebody — a person or {@code mvn modux:ai-complete} — writes it.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record UseCaseScenarioEntity(
        String id,
        String name,
        String text,
        /** What had happened before, or how things were. */
        List<ScenarioFactEntity> given,
        /** What the use case is asked with: values of the fields of its input model. */
        Map<String, String> when,
        /** What has happened after, how things are left, or the rule that refuses it. */
        List<ScenarioFactEntity> then,
        /** What it answers: values of the fields of its output model. */
        Map<String, String> result,
        /** The requirements it proves: they are met while its test passes. */
        List<String> requirementIds) {

    public UseCaseScenarioEntity(String id, String name, String text) {
        this(id, name, text, null, null, null, null, null);
    }

    public List<ScenarioFactEntity> given() {
        return given == null ? List.of() : given;
    }

    public Map<String, String> when() {
        return when == null ? Map.of() : when;
    }

    public List<ScenarioFactEntity> then() {
        return then == null ? List.of() : then;
    }

    public Map<String, String> result() {
        return result == null ? Map.of() : result;
    }

    public List<String> requirementIds() {
        return requirementIds == null ? List.of() : requirementIds;
    }
}
