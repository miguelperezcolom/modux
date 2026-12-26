package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * How a mapping rule fills its target field. Prefer {@code transform} (+ {@code argument}): a closed
 * catalog the generator translates. {@code inputExpression} / {@code outputExpression} are Java
 * written into the model — the escape hatch, flagged by the lint ({@code mapping-embedded-code}).
 *
 * @param inputExpression  Java condition over {@code source}: this expression applies only when it holds
 * @param outputExpression Java over {@code source} giving the target value
 * @param transform        a transformation of the rule's source field (wins over outputExpression)
 * @param argument         what the transform needs: a pattern, a power of ten, a template, a value
 */
public record ModelMappingExpressionEntity(
        String id,
        String inputExpression,
        String outputExpression,
        MappingTransform transform,
        String argument
) {

    /** Backward-compatible constructor (pre-transform callers and stores). */
    public ModelMappingExpressionEntity(String id, String inputExpression, String outputExpression) {
        this(id, inputExpression, outputExpression, null, null);
    }
}
