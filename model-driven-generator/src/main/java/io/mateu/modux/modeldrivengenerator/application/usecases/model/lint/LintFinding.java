package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import java.util.List;

/**
 * One issue found by a {@link LintRule} on a specific model element.
 *
 * @param fixes what would settle it, for the editor to offer; empty when only a person can say
 * @param declares what the code of a custom step does and the model could say, the same way
 */
public record LintFinding(
        String ruleId,
        LintSeverity severity,
        String elementType,
        String elementId,
        String elementName,
        String message,
        List<Fix> fixes,
        List<Declaration> declares
) {
    /** Add a field to a model: the one that brings the value. */
    public record Fix(String field, String type, String modelId, String modelName) {}

    /** Say in a custom step what its code does: {@code id} goes into its {@code field}. */
    public record Declaration(String useCaseId, String stepId, String field, String id, String name) {}

    public LintFinding(String ruleId, LintSeverity severity, String elementType, String elementId, String elementName, String message, List<Fix> fixes) {
        this(ruleId, severity, elementType, elementId, elementName, message, fixes, List.of());
    }

    public LintFinding(String ruleId, LintSeverity severity, String elementType, String elementId, String elementName, String message) {
        this(ruleId, severity, elementType, elementId, elementName, message, List.of());
    }
}
