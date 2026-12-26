package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/**
 * The explicit state machine of an aggregate (e.g. Booking: pending → confirmed → checkedIn →
 * checkedOut / cancelled). Making the lifecycle first-class lets the generator derive transition
 * guards (illegal transition = domain error), one domain event per transition, state diagrams, and
 * state-aware UI affordances — instead of leaving the machine implicit across operations and
 * invariants. The linter validates it (unreachable states, transitions referencing missing
 * operations, terminal states with outgoing transitions declared twice, …).
 */
public record LifecycleEntity(
        /** Field of the aggregate's model that holds the current state (defaults to "status"). */
        String stateField,
        String initialState,
        List<String> states,
        List<LifecycleTransitionEntity> transitions,
        /**
         * The states in which an editable aggregate can still be changed field by field (a draft);
         * empty = in any state. Its operations move it between states regardless.
         */
        List<String> editableStates,
        /**
         * States as configuration data (X-15): a code table whose active codes are the states; its
         * extra fields are the state's attributes, read in guards and rules as {@code state.<field>}
         * ({@code state.deductInventory}). Null: the states are the fixed {@code states} list.
         */
        String statesFrom,
        /**
         * Allowed moves as configuration data (X-15): a code table whose rows (fields
         * {@code fromState}, {@code toState}) say which state may follow which. Every change of
         * the state, by any operation or edit, must be one of its active rows (409 otherwise).
         */
        String transitionsFrom,
        /**
         * The operation that moves the aggregate to the state its input names (a field
         * {@code target}, else the input's first field), validated against {@code transitionsFrom}:
         * one generic «change status» instead of one operation per move.
         */
        String changeOperationId
) {

    /** Backward-compatible constructor (pre-X-15 callers). */
    public LifecycleEntity(String stateField, String initialState, List<String> states,
                           List<LifecycleTransitionEntity> transitions, List<String> editableStates) {
        this(stateField, initialState, states, transitions, editableStates, null, null, null);
    }

    public LifecycleEntity {
        if (states == null) states = List.of();
        if (transitions == null) transitions = List.of();
        if (editableStates == null) editableStates = List.of();
    }

    /** Backward-compatible constructor (pre-editableStates callers). */
    public LifecycleEntity(String stateField, String initialState, List<String> states,
                           List<LifecycleTransitionEntity> transitions) {
        this(stateField, initialState, states, transitions, List.of(), null, null, null);
    }
}
