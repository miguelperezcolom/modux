package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * One allowed transition of an aggregate's {@link LifecycleEntity lifecycle}: invoking
 * {@code operationId} while the aggregate is in {@code fromState} moves it to {@code toState},
 * optionally guarded by a boolean expression over the aggregate's model.
 *
 * <p>The guard is written in the comparison language of invariants ({@code balance == 0},
 * {@code state.allowPickup}) and read after the operation ran. Several transitions of one operation
 * from one state are tried in order: the first whose guard holds (or that has none) wins; when every
 * one is guarded and none holds, the operation is refused (409, with the {@code description}).
 */
public record LifecycleTransitionEntity(
        String id,
        String fromState,
        String toState,
        String operationId,
        String guard,
        String description
) {
}
