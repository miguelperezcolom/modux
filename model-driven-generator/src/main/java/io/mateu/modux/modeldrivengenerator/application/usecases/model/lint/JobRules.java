package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScheduledTriggerEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScopeEntity;
import org.springframework.scheduling.support.CronExpression;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** What runs on its own can run when, and for whom, the model says. */
public final class JobRules {

    private static final String RULE = "scheduled-job";

    private JobRules() {
    }

    public static List<LintFinding> check(Collection<Object> elements) {
        var findings = new ArrayList<LintFinding>();
        var projects = elements.stream().filter(ProjectEntity.class::isInstance).map(ProjectEntity.class::cast).toList();
        var scoped = projects.stream().anyMatch(p -> p.scope() != null || "SHARED_SCHEMA".equals(p.tenancyStrategy()));
        var values = projects.stream().map(ProjectEntity::scope).filter(java.util.Objects::nonNull).map(ScopeEntity::values).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        for (var project : projects) {
            if (project.scope() != null && project.scope().values() != null) kept(project, project.scope().values(), elements, findings);
        }
        for (var element : elements) {
            if (!(element instanceof ScheduledTriggerEntity t)) continue;
            if (t.after() != null && !t.afterBusinessDate()) findings.add(finding(LintSeverity.ERROR, t, "It runs after '" + t.after() + "': the only thing it can follow is " + ScheduledTriggerEntity.BUSINESS_DATE_ROLLED + "."));
            var cron = t.cronExpression();
            if (t.afterBusinessDate() && cron != null && !cron.isBlank()) findings.add(finding(LintSeverity.WARNING, t, "It runs after the business date moves on: its cron is not used."));
            if (!t.afterBusinessDate() && cron != null && !cron.isBlank() && !CronExpression.isValidExpression(cron)) {
                findings.add(finding(LintSeverity.ERROR, t, "'" + cron + "' is not a cron of six fields (second, minute, hour, day of month, month, day of week): the service would not start."));
            }
            if (!Boolean.TRUE.equals(t.perScope())) continue;
            if (!scoped) findings.add(finding(LintSeverity.ERROR, t, "It runs once for each scope, and the project has none."));
            var here = elements.stream().filter(BoundedContextEntity.class::isInstance).map(BoundedContextEntity.class::cast)
                    .filter(c -> c.scheduledTriggerIds() != null && c.scheduledTriggerIds().contains(t.id())).findFirst().orElse(null);
            if (values != null && here != null && (here.aggregateIds() == null || !here.aggregateIds().contains(values.aggregateId()))) {
                findings.add(finding(LintSeverity.WARNING, t, "The scopes are kept in another context: here they are taken from modux.scope.values, in the configuration."));
            }
        }
        return findings;
    }

    private static void kept(ProjectEntity project, ScopeEntity.ScopeValues values, Collection<Object> elements, List<LintFinding> findings) {
        var aggregate = elements.stream().filter(AggregateEntity.class::isInstance).map(AggregateEntity.class::cast).filter(a -> a.id().equals(values.aggregateId())).findFirst().orElse(null);
        var model = aggregate == null ? null : elements.stream().filter(ModelEntity.class::isInstance).map(ModelEntity.class::cast).filter(m -> m.id().equals(aggregate.modelId())).findFirst().orElse(null);
        String problem = null;
        if (aggregate == null) problem = "The list of scopes is in '" + values.aggregateId() + "', which is not an aggregate.";
        else if (aggregate.eventSourcingEnabled()) problem = "The list of scopes is in " + aggregate.name() + ", which is event-sourced: it has to be in one with a table of its own.";
        else if (!"id".equals(values.field()) && (model == null || model.fields() == null || model.fields().stream().noneMatch(f -> f.name().equals(values.field()) && f.basicType()))) {
            problem = "The list of scopes is in '" + values.field() + "', which " + aggregate.name() + " does not have.";
        }
        if (problem != null) findings.add(new LintFinding(RULE, LintSeverity.ERROR, "Project", project.id(), project.name(), problem));
    }

    private static LintFinding finding(LintSeverity severity, ScheduledTriggerEntity t, String message) {
        return new LintFinding(RULE, severity, "ScheduledTrigger", t.id(), t.name(), message);
    }
}
