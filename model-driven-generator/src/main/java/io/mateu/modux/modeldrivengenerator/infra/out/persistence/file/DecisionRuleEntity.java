package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/** What an accepted decision makes the model keep to; {@code modux:validate} tells who does not. */
public record DecisionRuleEntity(
        /** NO_CALLS, NO_DEPENDENCY or ONLY_FROM. */
        DecisionRuleKind kind,
        /** Contexts, services (every context they hold) or external systems. */
        List<String> fromIds,
        /** Contexts, services (every context they hold) or external systems. */
        List<String> toIds,
        /** What already breaks it and is put up with, such as a use case: it is a warning and not an error. */
        List<String> exceptIds
) {
    public DecisionRuleEntity {
        if (fromIds == null) fromIds = List.of();
        if (toIds == null) toIds = List.of();
        if (exceptIds == null) exceptIds = List.of();
    }
}
