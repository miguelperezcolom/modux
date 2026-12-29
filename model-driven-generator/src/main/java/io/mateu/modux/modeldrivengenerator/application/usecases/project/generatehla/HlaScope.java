package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.CatalogReflection;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.Decisions;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelSnapshot;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.HlaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ViewDocument;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** What an HLA is about: what its views show, with what is inside of it, and its decisions. */
public final class HlaScope {

    /** The lists of a context that say what is its own, unlike the decisions it cites. */
    private static final java.util.regex.Pattern OWNS = java.util.regex.Pattern.compile("(?!decision)\\w+Ids");

    /** Its views, by file, in order. */
    public final Map<String, ViewDocument> views = new LinkedHashMap<>();
    /** The files it names that are not a view of this project. */
    public final Set<String> missing = new java.util.LinkedHashSet<>();
    private final Set<String> ids = new HashSet<>();

    /** {@code projectFolder}: where its views are named from. */
    public HlaScope(HlaEntity hla, Collection<?> elements, Path projectFolder) {
        for (var shown : hla.views()) {
            ViewDocument.read(projectFolder, shown.view()).ifPresentOrElse(v -> views.putIfAbsent(shown.view(), v), () -> missing.add(String.valueOf(shown.view())));
        }
        views.values().forEach(v -> ids.addAll(v.memberIds()));
        ids.addAll(hla.decisionIds());
        for (var element : elements) {
            if (element instanceof Identifiable i && ids.contains(i.id())) ids.addAll(CatalogReflection.ids(element));
        }
    }

    /** Whether the reader sees it: drawn, inside something drawn, or one of the decisions. */
    public boolean shows(String id) {
        return ids.contains(id);
    }

    /**
     * The model with only what is shown, and the contexts it belongs to. What joins two things stays when
     * both are there, drawn or not: leaving it out would say that they have nothing to do with each other.
     */
    ModelSnapshot of(ModelSnapshot m) {
        var shown = new HashSet<>(ids);
        for (var element : List.of(m.aggregates(), m.useCases(), m.queryServices(), m.readModels(), m.externalSystems(), m.processes())) {
            // a rule or an operation drawn on its own brings what it is part of
            for (var e : element) if (CatalogReflection.ids(e).stream().anyMatch(ids::contains)) shown.add(e.id());
        }
        var contexts = m.boundedContexts().stream().filter(c -> shown.contains(c.id())
                || CatalogReflection.references(c).stream().anyMatch(r -> OWNS.matcher(r.path()).matches() && shown.contains(r.id()))
                || m.queryServices().stream().anyMatch(q -> shown.contains(q.id()) && c.id().equals(q.boundedContextId()))
                || m.readModels().stream().anyMatch(r -> shown.contains(r.id()) && c.id().equals(r.boundedContextId()))).toList();
        var contextIds = new HashSet<String>();
        contexts.forEach(c -> contextIds.add(c.id()));
        var modules = m.modules().stream().filter(x -> contextIds.contains(x.boundedContextId())).toList();
        var moduleIds = new HashSet<String>();
        modules.forEach(x -> moduleIds.add(x.id()));
        var services = m.services().stream().filter(s -> shown.contains(s.id()) || s.moduleIds() != null && s.moduleIds().stream().anyMatch(moduleIds::contains)).toList();
        var aggregates = only(m.aggregates(), shown);
        var useCases = only(m.useCases(), shown);
        var queries = only(m.queryServices(), shown);
        var externals = only(m.externalSystems(), shown);
        var events = only(m.domainEvents(), shown);
        // what took the place of a decision may not be told here; that it no longer stands, always
        var decisions = new Decisions(m.decisions());
        return new ModelSnapshot(m.projects(), services, contexts, aggregates, models(m, List.of(aggregates, useCases, queries, events)), useCases,
                events, only(m.integrationEvents(), shown), m.subscriptions(), m.projections(), only(m.readModels(), shown), m.sagas(),
                m.flows().stream().filter(f -> contextIds.contains(f.targetBoundedContextId())).toList(), only(m.processes(), shown),
                only(m.decisions().stream().map(decisions::told).toList(), shown), m.pages(), queries, m.modelMappings(), m.entities(), m.workflows(), m.aiAgents(), m.rags(),
                only(m.apis(), shown), m.mcpGateways(), modules, m.roles(), only(m.uiAdapters(), shown), m.domainServices(), m.applicationEvents(),
                m.interactions(), externals, m.contextMapRelations().stream()
                        .filter(r -> contextIds.contains(r.sourceBoundedContextId()) && contextIds.contains(r.targetBoundedContextId())).toList(),
                m.deployments(), m.gateways(), m.valueObjects());
    }

    private static <T extends Identifiable> List<T> only(List<T> elements, Set<String> ids) {
        Predicate<T> in = e -> ids.contains(e.id());
        return elements.stream().filter(in).toList();
    }

    /** The data models of those elements, and the ones inside them. */
    private static List<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity> models(ModelSnapshot m, List<List<? extends Identifiable>> owners) {
        var byId = new HashMap<String, Object>();
        m.models().forEach(x -> byId.put(x.id(), x));
        var pending = new ArrayDeque<Object>();
        owners.forEach(pending::addAll);
        var reached = new HashSet<String>();
        while (!pending.isEmpty()) {
            for (var reference : CatalogReflection.references(pending.poll())) {
                if (byId.containsKey(reference.id()) && reached.add(reference.id())) pending.add(byId.get(reference.id()));
            }
        }
        return m.models().stream().filter(x -> reached.contains(x.id())).toList();
    }
}
