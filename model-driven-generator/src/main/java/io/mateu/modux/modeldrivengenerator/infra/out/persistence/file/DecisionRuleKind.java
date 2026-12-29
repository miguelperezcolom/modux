package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** What a decision can ask of the model. A closed list: it is not a language. */
public enum DecisionRuleKind {
    /** None of {@code from} calls any of {@code to}. Hearing its events is not calling it. */
    NO_CALLS,
    /** None of {@code from} knows of any of {@code to}: it does not call it, hear its events or copy its data. */
    NO_DEPENDENCY,
    /** Nobody but {@code from} calls {@code to}. */
    ONLY_FROM
}
