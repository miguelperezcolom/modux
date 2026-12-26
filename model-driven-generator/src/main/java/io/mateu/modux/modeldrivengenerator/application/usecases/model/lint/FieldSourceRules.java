package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase.FieldGap;

import java.util.List;

/**
 * Every field has to come from somewhere. One with no origin is generated empty, and nobody finds
 * out until somebody misses the value: it is said here, with what would give it one.
 */
public final class FieldSourceRules {

    private FieldSourceRules() {
    }

    public static List<LintFinding> check(List<FieldGap> gaps) {
        return gaps.stream().map(gap -> new LintFinding("field-without-source",
                gap.required() ? LintSeverity.WARNING : LintSeverity.INFO,
                gap.elementType(), gap.elementId(), gap.elementName(), message(gap), gap.fixes())).toList();
    }

    private static String message(FieldGap gap) {
        var one = gap.fields().size() == 1;
        var text = new StringBuilder("Nothing gives a value to ").append(String.join(", ", gap.fields()))
                .append(" of ").append(gap.target()).append(": ");
        // an answer is built whole or not at all
        if ("its answer".equals(gap.target())) text.append("it answers nothing (null). ");
        else text.append(one ? "it is left empty. " : "they are left empty. ");
        gap.near().forEach((field, has) -> text.append("Is ").append(field).append(" the '").append(has).append("' it already has? Use the same name or a mapping. "));
        return text.append(switch (gap.elementType()) {
            case "ProjectionEntity" -> "Add " + (one ? "it" : "them") + " to an event it hears, map " + (one ? "it" : "them") + ", or take " + (one ? "it" : "them") + " off the read model.";
            case "SubscriptionEntity" -> "Add " + (one ? "it" : "them") + " to the message, or map " + (one ? "it" : "them") + " from what the message brings.";
            default -> "Add " + (one ? "it" : "them") + " to the command, read what holds " + (one ? "it" : "them") + " in an earlier step, or add a Custom step that works "
                    + (one ? "it" : "them") + " out.";
        }).toString();
    }
}
