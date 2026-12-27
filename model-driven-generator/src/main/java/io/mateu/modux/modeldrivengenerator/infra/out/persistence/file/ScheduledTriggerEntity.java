package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

public record ScheduledTriggerEntity(
        String id,
        String name,
        String cronExpression,
        String timezone,
        String useCaseId,
        String modelMappingId,
        String description,
        String executionEnvironment,
        String lockProvider,
        Long maxExecutionTimeMs,
        String failureNotificationEmail,
        String misfirePolicy,
        boolean allowConcurrentExecution,
        boolean retryOnFailure,
        Integer retryCount,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** One run for each scope of the project, working in it, instead of a single one that sees them all. */
        Boolean perScope,
        /** What it runs after, instead of at a time: BUSINESS_DATE_ROLLED, once the day of a scope is closed. */
        String after
) implements Identifiable {

    public static final String BUSINESS_DATE_ROLLED = "BUSINESS_DATE_ROLLED";

    public ScheduledTriggerEntity(String id, String name, String cronExpression, String timezone, String useCaseId, String modelMappingId,
                                  String description, String executionEnvironment, String lockProvider, Long maxExecutionTimeMs,
                                  String failureNotificationEmail, String misfirePolicy, boolean allowConcurrentExecution,
                                  boolean retryOnFailure, Integer retryCount, String projectId) {
        this(id, name, cronExpression, timezone, useCaseId, modelMappingId, description, executionEnvironment, lockProvider, maxExecutionTimeMs,
                failureNotificationEmail, misfirePolicy, allowConcurrentExecution, retryOnFailure, retryCount, projectId, null, null);
    }

    public boolean afterBusinessDate() {
        return BUSINESS_DATE_ROLLED.equals(after);
    }

    /** The same trigger, run for whom and after what the other one says. */
    public ScheduledTriggerEntity runAs(ScheduledTriggerEntity other) {
        return other == null ? this : new ScheduledTriggerEntity(id, name, cronExpression, timezone, useCaseId, modelMappingId, description, executionEnvironment,
                lockProvider, maxExecutionTimeMs, failureNotificationEmail, misfirePolicy, allowConcurrentExecution, retryOnFailure, retryCount, projectId,
                other.perScope(), other.after());
    }
}
