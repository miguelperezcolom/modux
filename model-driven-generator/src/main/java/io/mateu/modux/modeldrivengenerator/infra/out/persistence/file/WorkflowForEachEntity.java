package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * Multi-instance: a workflow step that runs once per element of a list. It becomes EventConductor's
 * {@code forEach} on that step.
 *
 * @param items JEXL over the process variables giving the list ({@code allocations}, {@code order.lines})
 * @param as the variable an iteration finds its element in (default {@code item}); a use case input
 *     field with this name receives the element
 * @param mode {@code parallel} (default) or {@code sequential}
 * @param maxConcurrency parallel only: the most iterations at once (null = no limit)
 * @param output a process variable that receives one element per item when the step completes
 * @param onIterationFailure {@code failFast} (default), {@code continue} or {@code compensateAll}
 */
@lombok.Builder(toBuilder = true)
public record WorkflowForEachEntity(String items, String as, String mode, Integer maxConcurrency,
                                    String output, String onIterationFailure) {

    /** The iteration variable: {@code as}, or EventConductor's default. */
    public String variable() {
        return as == null || as.isBlank() ? "item" : as;
    }
}
