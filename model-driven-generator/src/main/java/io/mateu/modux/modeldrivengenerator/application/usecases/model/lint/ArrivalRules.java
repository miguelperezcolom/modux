package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.subscription.vo.SubscriptionActionType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;
import org.springframework.expression.ParseException;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * What arrives (a message, a change of a table, a row of somebody else): that it can be told apart, put
 * in its order and translated to what is done with it.
 */
public final class ArrivalRules {

    private ArrivalRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (element instanceof SubscriptionEntity s) subscription(s, elements, findings);
            if (element instanceof ProjectionEntity p) projection(p, elements, findings);
            if (element instanceof EventAggregationEntity a) aggregation(a, elements, findings);
            if (element instanceof ExternalSystemEntity x) for (var t : x.tables() == null ? List.<ExternalSystemTableEntity>of() : x.tables()) {
                if (!blank(t.modelId()) && model(elements, t.modelId()) == null) {
                    findings.add(new LintFinding("arrival", LintSeverity.ERROR, "ExternalSystem", x.id(), x.name(), "Table '" + t.name() + "': there is no model '" + t.modelId() + "'."));
                }
            }
            if (element instanceof ScheduledTriggerEntity t && !blank(t.modelMappingId())) {
                findings.add(new LintFinding("arrival", LintSeverity.WARNING, "ScheduledTrigger", t.id(), t.name(), "Its mapping is not used: a time that comes brings nothing to translate."));
            }
        }
        return findings;
    }

    private static void subscription(SubscriptionEntity s, Collection<?> elements, List<LintFinding> findings) {
        var said = new Said("Subscription", s.id(), s.name(), findings);
        var table = blank(s.externalTableId()) ? null : table(elements, s.externalTableId());
        if (!blank(s.externalTableId())) {
            if (table == null) said.error("There is no table '" + s.externalTableId() + "'.");
            else if (table.changeCapture() == null) said.error("The changes of the table '" + table.name() + "' are not captured; set its changeCapture.");
            if (!blank(s.topicName())) said.warn("It listens to the table: its topic '" + s.topicName() + "' is not used.");
        }
        var payload = model(elements, !blank(s.inputModelId()) ? s.inputModelId() : table == null ? null : table.modelId());
        if (table != null && payload == null) said.warn("Nobody says what a row of '" + table.name() + "' is: give the table a model (modelId), or it cannot be translated nor checked.");
        var keeps = (s.actions() == null ? List.<SubscriptionActionEntity>of() : s.actions()).stream().anyMatch(a -> a.type() == SubscriptionActionType.KeepAggregate);
        if (table != null && payload != null && !keeps && fields(payload).noneMatch(f -> "CHANGE_KIND".equals(f.systemValue()))) {
            said.warn("Deletions are not told: no field of '" + payload.name() + "' says what happened to the row (systemValue CHANGE_KIND).");
        }
        if (!blank(s.filterExpression())) {
            try {
                new SpelExpressionParser().parseExpression(s.filterExpression());
            } catch (ParseException | IllegalStateException e) {
                said.error("Its filter cannot be read: " + s.filterExpression() + " (" + e.getMessage() + ")");
            }
        }
        if (!blank(s.idempotencyKeyField())) {
            var field = field(payload, s.idempotencyKeyField());
            if (!s.idempotencyEnabled()) said.warn("It says what identifies an event (idempotencyKeyField), but not to do it once (idempotencyEnabled).");
            else if (same(s.idempotencyKeyField(), "id") || field != null && Boolean.TRUE.equals(field.identifier())) {
                said.warn("'" + s.idempotencyKeyField() + "' looks like the id of what the event is about: a second event about the same would count as repeated, and would not be done. Use the id of the event itself, or none.");
            }
        }
        if (s.ordering() != null) ordering(s, payload, said);
        for (var a : s.actions() == null ? List.<SubscriptionActionEntity>of() : s.actions()) {
            var useCase = blank(a.useCaseId()) ? null : all(elements, UseCaseEntity.class).filter(u -> a.useCaseId().equals(u.id())).findFirst().orElse(null);
            var kept = a.type() == SubscriptionActionType.KeepAggregate ? takenOver(s, a, payload, elements, said) : null;
            mapping(a.modelMappingId(), payload == null ? null : payload.id(), useCase != null ? useCase.inputModelId() : kept != null ? kept.modelId() : null, "Action '" + a.name() + "'", elements, said);
        }
    }

    /** An aggregate that is a copy of what another system keeps: that each row can be told which one it is, and who decides. */
    private static AggregateEntity takenOver(SubscriptionEntity s, SubscriptionActionEntity a, ModelEntity payload, Collection<?> elements, Said said) {
        var context = all(elements, BoundedContextEntity.class).filter(c -> c.subscriptionIds() != null && c.subscriptionIds().contains(s.id())).findFirst().orElse(null);
        var aggregate = all(elements, AggregateEntity.class).filter(x -> x.id().equals(a.aggregateId())).findFirst().orElse(null);
        if (aggregate == null || context != null && (context.aggregateIds() == null || !context.aggregateIds().contains(aggregate.id()))) {
            said.error("Action '" + a.name() + "': it does not say which aggregate of its context is taken over (aggregateId).");
            return null;
        }
        if (aggregate.eventSourcingEnabled()) said.error("'" + aggregate.name() + "' is event-sourced: there are no events of what it was in the other system.");
        var key = aggregate.uniqueKeys() == null ? null : aggregate.uniqueKeys().stream().filter(k -> k != null && !k.isEmpty()).findFirst().orElse(null);
        if (key == null) said.error("'" + aggregate.name() + "' needs a unique key (uniqueKeys): without it nobody knows which one each row is.");
        else {
            var mapping = all(elements, ModelMappingEntity.class).filter(m -> m.id().equals(a.modelMappingId())).findFirst().orElse(null);
            var model = model(elements, aggregate.modelId());
            for (var name : key) {
                var field = field(model, name);
                var filled = mapping != null && (mapping.hasCustomPart() || field != null && mapping.rules() != null
                        && mapping.rules().stream().anyMatch(r -> field.id().equals(r.targetFieldId()) || name.equals(r.targetFieldId()) || name.equals(r.targetPath())));
                if (!filled && payload != null && field(payload, name) == null) said.error("Nothing that comes says the '" + name + "' of '" + aggregate.name() + "', which is part of its unique key.");
            }
        }
        if (all(elements, SubscriptionEntity.class).filter(x -> x.actions() != null).flatMap(x -> x.actions().stream())
                .filter(x -> x.type() == SubscriptionActionType.KeepAggregate && aggregate.id().equals(x.aggregateId())).count() > 1) {
            said.error("'" + aggregate.name() + "' is taken over twice: it can only be a copy of one thing.");
        }
        if ((a.roles() == null || a.roles().isEmpty()) && all(elements, RoleEntity.class).findAny().isPresent()) {
            said.error("Action '" + a.name() + "': it does not say who decides where '" + aggregate.name() + "' is kept (roles); anybody who signs in could.");
        }
        return aggregate;
    }

    private static void ordering(SubscriptionEntity s, ModelEntity payload, Said said) {
        var o = s.ordering();
        for (var f : new String[][]{{"keyField", o.keyField(), "among what order is kept"}, {"sequenceField", o.sequenceField(), "what goes first"}}) {
            if (blank(f[1])) said.error("Its order does not say " + f[2] + " (" + f[0] + ").");
            else if (payload != null && field(payload, f[1]) == null) said.error("Its order speaks of '" + f[1] + "', which '" + payload.name() + "' does not have.");
        }
        var sequence = field(payload, o.sequenceField());
        if (sequence != null && !List.of(FieldDataType.integer, FieldDataType.number, FieldDataType.dateTime).contains(sequence.type())) {
            said.error("'" + sequence.name() + "' cannot say what goes first: it is neither a number nor a moment.");
        }
        if (o.mode() == null) said.error("Its order does not say whether only the newest matters (LATEST) or they go one after another (CONSECUTIVE).");
        if (o.mode() != SubscriptionOrderingEntity.Mode.CONSECUTIVE) return;
        if (sequence != null && sequence.type() == FieldDataType.dateTime) said.error("Moments have no next one: with '" + sequence.name() + "' the order can only be LATEST.");
        if (o.waitSeconds() == null) said.warn("If one never arrives, what comes after it waits for ever: say how long (waitSeconds).");
        else if (o.waitSeconds() < 1) said.error("What it waits for is of a second at least (waitSeconds).");
    }

    private static void projection(ProjectionEntity p, Collection<?> elements, List<LintFinding> findings) {
        var said = new Said("Projection", p.id(), p.name(), findings);
        var shown = all(elements, ReadModelEntity.class).filter(r -> r.id().equals(p.readModelId())).map(ReadModelEntity::modelId).findFirst().orElse(null);
        if (!blank(p.modelMappingId())) {
            var table = blank(p.sourceExternalTableId()) ? null : table(elements, p.sourceExternalTableId());
            if (table == null && blank(p.sourceExternalUseCaseId())) said.warn("Its mapping is not used: it does not read from an external system. Each event it handles has its own.");
            mapping(p.modelMappingId(), table == null ? null : table.modelId(), shown, "It", elements, said);
        }
        for (var h : p.handlers() == null ? List.<ProjectionEventHandlerEntity>of() : p.handlers()) {
            var payload = all(elements, DomainEventEntity.class).filter(e -> e.id().equals(h.domainEventId())).map(DomainEventEntity::modelId).filter(Objects::nonNull).findFirst().orElse(null);
            mapping(h.modelMappingId(), payload, shown, "'" + h.name() + "'", elements, said);
        }
    }

    private static void aggregation(EventAggregationEntity a, Collection<?> elements, List<LintFinding> findings) {
        var said = new Said("EventAggregation", a.id(), a.name(), findings);
        for (var s : a.sources() == null ? List.<EventAggregationSourceEntity>of() : a.sources()) {
            var table = blank(s.externalTableId()) ? null : table(elements, s.externalTableId());
            var row = table == null ? null : model(elements, table.modelId());
            for (var column : new String[]{s.keyField(), s.idField()}) {
                if (row != null && !blank(column) && field(row, column) == null) said.error("Source '" + s.name() + "': '" + row.name() + "' has no '" + column + "'.");
            }
            mapping(s.modelMappingId(), row == null ? null : row.id(), null, "Source '" + s.name() + "'", elements, said);
        }
    }

    /** That a mapping goes from what arrives to what is wanted; what is not known is not checked. */
    private static void mapping(String id, String from, String to, String where, Collection<?> elements, Said said) {
        if (blank(id)) return;
        var mapping = all(elements, ModelMappingEntity.class).filter(m -> m.id().equals(id)).findFirst().orElse(null);
        if (mapping == null) {
            said.error(where + ": there is no mapping '" + id + "'.");
            return;
        }
        if (from != null && !from.equals(mapping.sourceModelId())) said.error(where + ": '" + mapping.name() + "' translates from '" + name(elements, mapping.sourceModelId()) + "', and what arrives is '" + name(elements, from) + "'.");
        if (to != null && !to.equals(mapping.targetModelId())) said.error(where + ": '" + mapping.name() + "' translates to '" + name(elements, mapping.targetModelId()) + "', and what is wanted is '" + name(elements, to) + "'.");
    }

    private record Said(String type, String id, String name, List<LintFinding> findings) {
        void error(String message) {
            findings.add(new LintFinding("arrival", LintSeverity.ERROR, type, id, name, message));
        }

        void warn(String message) {
            findings.add(new LintFinding("arrival", LintSeverity.WARNING, type, id, name, message));
        }
    }

    private static ExternalSystemTableEntity table(Collection<?> elements, String id) {
        return all(elements, ExternalSystemEntity.class).filter(x -> x.tables() != null).flatMap(x -> x.tables().stream()).filter(t -> id.equals(t.id())).findFirst().orElse(null);
    }

    private static ModelEntity model(Collection<?> elements, String id) {
        return blank(id) ? null : all(elements, ModelEntity.class).filter(m -> id.equals(m.id())).findFirst().orElse(null);
    }

    private static String name(Collection<?> elements, String modelId) {
        var model = model(elements, modelId);
        return model == null ? modelId : model.name();
    }

    private static Stream<ModelFieldEntity> fields(ModelEntity model) {
        return model == null || model.fields() == null ? Stream.of() : model.fields().stream();
    }

    private static ModelFieldEntity field(ModelEntity model, String name) {
        return blank(name) ? null : fields(model).filter(f -> same(f.name(), name)).findFirst().orElse(null);
    }

    /** As the generated code reads them: ignoring case and underscores. */
    private static boolean same(String a, String b) {
        return a != null && b != null && a.replace("_", "").equalsIgnoreCase(b.replace("_", ""));
    }

    private static <T> Stream<T> all(Collection<?> elements, Class<T> type) {
        return elements.stream().filter(type::isInstance).map(type::cast);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
