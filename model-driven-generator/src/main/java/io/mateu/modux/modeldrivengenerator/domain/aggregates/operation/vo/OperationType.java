package io.mateu.modux.modeldrivengenerator.domain.aggregates.operation.vo;

public enum OperationType {
    CUSTOM,
    AUTO,
    /** The aggregate's factory: how a new one is born. */
    CREATE
}
