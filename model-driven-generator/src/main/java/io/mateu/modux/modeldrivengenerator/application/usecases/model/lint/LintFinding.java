package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import java.util.List;

/**
 * One issue found by a {@link LintRule} on a specific model element.
 *
 * @param fixes what would settle it, for the editor to offer; empty when only a person can say
 */
public record LintFinding(
        String ruleId,
        LintSeverity severity,
        String elementType,
        String elementId,
        String elementName,
        String message,
        List<Fix> fixes
) {
    /** Add a field to a model: the one that brings the value. */
    public record Fix(String field, String type, String modelId, String modelName) {}

    public LintFinding(String ruleId, LintSeverity severity, String elementType, String elementId, String elementName, String message) {
        this(ruleId, severity, elementType, elementId, elementName, message, List.of());
    }
}
