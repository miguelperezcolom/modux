package io.mateu.modux.modeldrivengenerator.domain.aggregates.subscription.vo;

public enum SubscriptionActionType {
    CallUseCase,
    StartSaga,
    UpdateProjection,
    /** An aggregate that is still kept in the system that sends this: a copy, until it is turned. */
    KeepAggregate,
    Custom
}
