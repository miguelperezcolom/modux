package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;
import org.springframework.expression.ParseException;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

/** An aggregation says what it joins, by what key, when it is complete and what it publishes. */
public final class AggregationRules {

    private AggregationRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) if (element instanceof EventAggregationEntity a) check(a, elements, findings);
        return findings;
    }

    private static void check(EventAggregationEntity a, Collection<?> elements, List<LintFinding> findings) {
        var context = all(elements, BoundedContextEntity.class).filter(c -> c.id().equals(a.boundedContextId())).findFirst().orElse(null);
        if (context == null) error(findings, a, "It does not say which bounded context joins them: without it nothing is generated.");
        var sources = a.sources() == null ? List.<EventAggregationSourceEntity>of() : a.sources();
        if (sources.isEmpty()) error(findings, a, "It joins nothing: add the tables or events it waits for.");
        var names = new HashSet<String>();
        for (var s : sources) {
            if (s.name() == null || !s.name().matches("[A-Za-z][A-Za-z0-9_]*")) {
                error(findings, a, "Source '" + s.name() + "' needs a name that conditions can use: letters, digits and '_'.");
            } else if (!names.add(s.name())) error(findings, a, "Two sources are called '" + s.name() + "'.");
            if (blank(s.keyField())) error(findings, a, "Source '" + s.name() + "' does not say by what it is joined (keyField).");
            if (blank(s.externalTableId()) == blank(s.eventId())) {
                error(findings, a, "Source '" + s.name() + "' needs a table or an event, and only one of them.");
            } else if (!blank(s.externalTableId())) {
                var table = all(elements, ExternalSystemEntity.class).filter(x -> x.tables() != null).flatMap(x -> x.tables().stream())
                        .filter(t -> s.externalTableId().equals(t.id())).findFirst().orElse(null);
                if (table == null) error(findings, a, "Source '" + s.name() + "': there is no table '" + s.externalTableId() + "'.");
                else if (table.changeCapture() == null) error(findings, a, "Source '" + s.name() + "': the changes of the table '" + table.name() + "' are not captured; set its changeCapture.");
            } else {
                var topic = all(elements, IntegrationEventEntity.class).filter(e -> s.eventId().equals(e.id())).map(e -> String.valueOf(e.topicName())).findFirst()
                        .or(() -> all(elements, DomainEventEntity.class).filter(e -> s.eventId().equals(e.id()) && e.publishAsIntegrationEvent()).map(e -> String.valueOf(e.topicName())).findFirst());
                if (topic.isEmpty()) error(findings, a, "Source '" + s.name() + "': '" + s.eventId() + "' is not an integration event, nor a domain event published as one.");
                else if (topic.get().isBlank() || topic.get().equals("null")) error(findings, a, "Source '" + s.name() + "': its event has no topic.");
            }
        }
        var event = published(a, a.integrationEventId(), "publishes", elements, findings);
        var later = blank(a.changedEventId()) ? null : published(a, a.changedEventId(), "publishes afterwards", elements, findings);
        expression(a, "completeWhen", a.completeWhen(), names, findings);
        var fields = java.util.stream.Stream.of(event, later).filter(java.util.Objects::nonNull)
                .flatMap(e -> all(elements, ModelEntity.class).filter(m -> m.id().equals(e.payloadModelId())))
                .filter(m -> m.fields() != null).flatMap(m -> m.fields().stream()).map(ModelFieldEntity::name).collect(Collectors.toSet());
        for (var v : a.values() == null ? List.<EventAggregationValueEntity>of() : a.values()) {
            if (!fields.contains(v.field())) error(findings, a, "The event has no field '" + v.field() + "'.");
            expression(a, "The value of '" + v.field() + "'", v.value(), names, findings);
        }
        if (blank(a.completeWhen()) && a.quietSeconds() == null && sources.stream().anyMatch(EventAggregationSourceEntity::many)) {
            warn(findings, a, "It is complete with the first one of those that are many: say how many are to come (completeWhen) or wait for them (quietSeconds).");
        }
        if (a.quietSeconds() != null && a.quietSeconds() < 1 || a.timeoutSeconds() != null && a.timeoutSeconds() < 1) {
            error(findings, a, "The times it waits for are of a second at least.");
        }
        if (a.onTimeout() != null && a.onTimeout() != EventAggregationEntity.OnTimeout.WAIT && a.timeoutSeconds() == null) {
            warn(findings, a, "It says what to do when the time is up, but not how long it waits (timeoutSeconds).");
        }
        if (context != null) {
            var modules = all(elements, ModuleEntity.class).filter(m -> context.id().equals(m.boundedContextId())).map(ModuleEntity::id).toList();
            all(elements, ServiceEntity.class).filter(s -> s.moduleIds() != null && s.moduleIds().stream().anyMatch(modules::contains) && !s.outboxEnabled())
                    .forEach(s -> warn(findings, a, "The service '" + s.name() + "' has no outbox: if it stops at the wrong moment the event can be lost or sent twice. Set outboxEnabled."));
        }
    }

    private static IntegrationEventEntity published(EventAggregationEntity a, String id, String what, Collection<?> elements, List<LintFinding> findings) {
        var event = all(elements, IntegrationEventEntity.class).filter(e -> e.id().equals(id)).findFirst().orElse(null);
        if (event == null) {
            error(findings, a, "What it " + what + " is not an integration event" + (blank(id) ? ": say which one." : ": '" + id + "'."));
        } else if (a.boundedContextId() != null && !a.boundedContextId().equals(event.boundedContextId())) {
            error(findings, a, "It " + what + " '" + event.name() + "', which belongs to another bounded context.");
        }
        return event;
    }

    /** What it starts with has to be one of the sources: {@code pedido.estado}, {@code #sum(lineas, 'importe')}. */
    private static void expression(EventAggregationEntity a, String where, String text, java.util.Set<String> sources, List<LintFinding> findings) {
        if (blank(text)) return;
        try {
            new SpelExpressionParser().parseExpression(text);
        } catch (ParseException | IllegalStateException e) {
            error(findings, a, where + " cannot be read: " + text + " (" + e.getMessage() + ")");
            return;
        }
        // without its texts; inside [ ] and { } names are those of a row
        var bare = text.replaceAll("'[^']*'", "''").replaceAll("\\[[^\\]]*]", "[]").replaceAll("\\{[^}]*}", "{}");
        var names = java.util.regex.Pattern.compile("(?<![\\w.#?])([A-Za-z_]\\w*)(?!\\w|\\s*\\()").matcher(bare);
        while (names.find()) {
            var name = names.group(1);
            if (!sources.contains(name) && !name.matches("(?i)and|or|not|true|false|null|eq|ne|lt|le|gt|ge|div|mod|between|matches|instanceof")) {
                error(findings, a, where + " speaks of '" + name + "', which is none of its sources.");
            }
        }
    }

    private static <T> java.util.stream.Stream<T> all(Collection<?> elements, Class<T> type) {
        return elements.stream().filter(type::isInstance).map(type::cast);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static void error(List<LintFinding> findings, EventAggregationEntity a, String message) {
        findings.add(new LintFinding("aggregation", LintSeverity.ERROR, "EventAggregation", a.id(), a.name(), message));
    }

    private static void warn(List<LintFinding> findings, EventAggregationEntity a, String message) {
        findings.add(new LintFinding("aggregation", LintSeverity.WARNING, "EventAggregation", a.id(), a.name(), message));
    }
}
