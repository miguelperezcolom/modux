package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.TemplateEscapes;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApplicationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EntityEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EnumEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EnumValueEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ReadModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ValueObjectEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * The language of the system ({@code docs/glossary.md}): what each bounded context calls things, and
 * what it means by it. Every word is an element of the model and its definition is that element's
 * description, so there is no second list to maintain. Things and events are listed even when nobody
 * has said what they mean (the gap is the point); actions, only when somebody has.
 */
public final class Glossary {

    /** @param definition null: nobody has said what it means */
    record Term(String name, String kind, String definition) {}

    private final SystemCatalogBuilder.Lookup model;

    public Glossary(SystemCatalogBuilder.Lookup model) {
        this.model = model;
    }

    /** The glossary of these contexts, or null when they have no words. */
    public String markdown(String project, List<BoundedContextEntity> contexts) {
        var sections = new LinkedHashMap<BoundedContextEntity, List<Term>>();
        contexts.stream().sorted(Comparator.comparing(BoundedContextEntity::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(BoundedContextEntity::id))
                .forEach(context -> {
                    var terms = terms(context);
                    if (!terms.isEmpty()) sections.put(context, terms);
                });
        if (sections.isEmpty()) return null;

        var md = new StringBuilder("# Glossary of ").append(TemplateEscapes.markdownText(project)).append("\n\n")
                .append("What each bounded context calls things. The definitions are the descriptions in the model: ")
                .append("change them there, this file is generated.\n\n");
        shared(sections, md);
        sections.forEach((context, terms) -> {
            md.append("## ").append(TemplateEscapes.markdownText(context.name())).append("\n\n");
            if (!blank(context.description())) md.append(TemplateEscapes.markdownText(context.description())).append("\n\n");
            md.append("| Term | What it is | Definition |\n|---|---|---|\n");
            for (var term : terms) {
                md.append("| ").append(TemplateEscapes.markdownText(term.name())).append(" | ").append(term.kind())
                        .append(" | ").append(definition(term)).append(" |\n");
            }
            var gaps = terms.stream().filter(t -> t.definition() == null).count();
            if (gaps > 0) md.append("\n").append(gaps).append(" of ").append(terms.size()).append(" without a definition.\n");
            md.append('\n');
        });
        return md.toString().stripTrailing() + "\n";
    }

    /** The words more than one context uses: each may mean its own thing by it. */
    private static void shared(Map<BoundedContextEntity, List<Term>> sections, StringBuilder md) {
        var uses = new TreeMap<String, Map<String, Term>>();
        sections.forEach((context, terms) -> terms.forEach(term ->
                uses.computeIfAbsent(term.name().toLowerCase(Locale.ROOT), k -> new LinkedHashMap<>()).putIfAbsent(context.name(), term)));
        uses.values().removeIf(byContext -> byContext.size() < 2);
        if (uses.isEmpty()) return;
        md.append("## The same word in several contexts\n\n| Term | Context | What it is | Definition |\n|---|---|---|---|\n");
        uses.values().forEach(byContext -> byContext.forEach((context, term) ->
                md.append("| ").append(TemplateEscapes.markdownText(term.name())).append(" | ").append(TemplateEscapes.markdownText(context))
                        .append(" | ").append(term.kind()).append(" | ").append(definition(term)).append(" |\n")));
        md.append('\n');
    }

    private static String definition(Term term) {
        return term.definition() == null ? "_Not defined_" : TemplateEscapes.markdownText(term.definition());
    }

    private List<Term> terms(BoundedContextEntity context) {
        var terms = new LinkedHashSet<Term>();
        var models = new LinkedHashSet<String>();
        for (var a : all(context.aggregateIds(), AggregateEntity.class)) {
            add(terms, a.name(), "Aggregate", a.description());
            models.add(a.modelId());
            actions(terms, a.operations(), a.name());
        }
        // an aggregate's entities belong to its context, whether or not the context lists them
        var entities = new LinkedHashSet<>(all(context.entityIds(), EntityEntity.class));
        model.all(EntityEntity.class).stream()
                .filter(e -> e.parentAggregateId() != null && ids(context.aggregateIds()).contains(e.parentAggregateId()))
                .forEach(entities::add);
        for (var e : entities) {
            add(terms, e.name(), "Entity", e.description());
            models.add(e.modelId());
        }
        for (var v : all(context.valueObjectIds(), ValueObjectEntity.class)) {
            add(terms, v.name(), "Value object", v.description());
            models.add(v.modelId());
        }
        for (var e : all(context.domainEventIds(), DomainEventEntity.class)) add(terms, e.name(), "Domain event", e.description());
        for (var e : all(context.applicationEventIds(), ApplicationEventEntity.class)) add(terms, e.name(), "Application event", e.description());
        for (var r : all(context.readModelIds(), ReadModelEntity.class)) add(terms, r.name(), "Read model", r.description());
        for (var s : all(context.domainServiceIds(), DomainServiceEntity.class)) {
            add(terms, s.name(), "Domain service", s.description());
            actions(terms, s.operations(), s.name());
        }
        for (var u : all(context.useCaseIds(), UseCaseEntity.class)) {
            if (!blank(u.description())) add(terms, u.name(), "Use case", u.description());
        }
        for (var e : enumsOf(models)) add(terms, e.name(), "Enumeration", valuesOf(e));
        return terms.stream().sorted(Comparator.comparing(Term::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Term::name).thenComparing(Term::kind)).toList();
    }

    private static void actions(Set<Term> terms, List<OperationEntity> operations, String owner) {
        if (operations == null) return;
        for (var o : operations) if (!blank(o.description())) add(terms, o.name(), "Operation of " + TemplateEscapes.markdownText(owner), o.description());
    }

    /** The enumerations the fields of these models are typed with, through the models nested in them. */
    private Set<EnumEntity> enumsOf(Set<String> modelIds) {
        var enums = new LinkedHashSet<EnumEntity>();
        var pending = new java.util.ArrayDeque<String>();
        modelIds.stream().filter(Objects::nonNull).forEach(pending::add);
        var seen = new java.util.HashSet<String>();
        while (!pending.isEmpty()) {
            var id = pending.poll();
            if (!seen.add(id)) continue;
            var fields = model.byId(id, ModelEntity.class).map(ModelEntity::fields).orElse(null);
            for (ModelFieldEntity field : fields == null ? List.<ModelFieldEntity>of() : fields) {
                if (field.enumId() != null) model.byId(field.enumId(), EnumEntity.class).ifPresent(enums::add);
                if (field.modelId() != null) pending.add(field.modelId());
            }
        }
        return enums;
    }

    private static String valuesOf(EnumEntity e) {
        if (e.values() == null || e.values().isEmpty()) return null;
        return "One of: " + e.values().stream().map(EnumValueEntity::name).filter(Objects::nonNull).collect(Collectors.joining(", "));
    }

    private static void add(Set<Term> terms, String name, String kind, String description) {
        if (!blank(name)) terms.add(new Term(name, kind, blank(description) ? null : description.strip()));
    }

    private <T> List<T> all(List<String> ids, Class<T> type) {
        var found = new ArrayList<T>();
        for (var id : ids(ids)) model.byId(id, type).ifPresent(found::add);
        return found;
    }

    private static List<String> ids(List<String> ids) {
        return ids == null ? List.of() : ids;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
