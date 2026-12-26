package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/** Something a scenario takes for granted or expects. It names one thing: an event, an aggregate or a rule. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ScenarioFactEntity(
        /** An event that has happened: of domain, application or integration. */
        String eventId,
        /** An aggregate, as it is. */
        String aggregateId,
        /** Only after: the rule that refuses it. */
        String invariantId,
        /** Example values, by the name of the field. */
        Map<String, String> values) {

    public Map<String, String> values() {
        return values == null ? Map.of() : values;
    }
}
