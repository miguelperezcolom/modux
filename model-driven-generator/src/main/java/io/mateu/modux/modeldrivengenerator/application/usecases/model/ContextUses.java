package io.mateu.modux.modeldrivengenerator.application.usecases.model;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Who uses whom, between contexts and external systems, as it is generated: from the references the
 * elements make, not from the relations somebody drew. An app or a role that shows or allows things
 * of several contexts is of none of them, and does not count.
 */
public final class ContextUses {

    /**
     * {@code element}, of {@code from}, uses {@code target}, of {@code to}. {@code call}: it asks it for
     * something and waits, or tells it to do something; otherwise it only hears its events, copies its
     * data or refers to it.
     */
    public record Use(Object element, String from, String to, String target, boolean call) {}

    /** What answers when it is called. */
    private static final Set<Class<?>> CALLED = Set.of(UseCaseEntity.class, QueryServiceEntity.class, AggregateEntity.class,
            ReadModelEntity.class, DomainServiceEntity.class, ApiEntity.class, WorkflowEntity.class, SagaEntity.class, CodeTableEntity.class);

    /** They work with what others tell or have, once it has happened. */
    private static final Set<Class<?>> LISTENERS = Set.of(ProjectionEntity.class, EventAggregationEntity.class, NotificationEntity.class);

    /** Fields that point at something of another without calling it. */
    private static final Set<String> MENTIONS = Set.of("referenceAggregateId", "rowActionForAggregateId", "readSideBoundedContextId");

    /** They tell, draw, list or deploy; what they point at is used by somebody else. */
    private static final Set<Class<?>> OUTSIDE = Set.of(DecisionEntity.class, RequirementEntity.class, FunctionalAnalysisEntity.class,
            HlaEntity.class, WorkshopEntity.class, StoryEntity.class, InteractionEntity.class, SolutionEntity.class, ViewEntity.class,
            DiagramEntity.class, NoteEntity.class, AreaEntity.class, ArchimateElementEntity.class, ArchimateRelationEntity.class,
            ContextMapRelationEntity.class, ProjectEntity.class, ServiceEntity.class, ModuleEntity.class, DeploymentEntity.class,
            UiAdapterEntity.class, UiEntity.class, UiShellEntity.class, RoleEntity.class, ApiEntity.class, ProxyApiEntity.class, EtlFlowEntity.class);

    private final Map<String, Object> roots = new LinkedHashMap<>();
    private final Map<String, Object> rootOf = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    private final Map<String, Set<String>> owners = new HashMap<>();
    private final Map<String, Set<String>> events = new HashMap<>();
    private final Set<Use> uses = new LinkedHashSet<>();

    public ContextUses(Collection<?> elements) {
        for (var e : elements) {
            var id = FutureElements.idOf(e);
            if (id == null) continue;
            // an element and its own data may share the id: the element is the one that is used
            if (!(e instanceof ModelEntity) || !roots.containsKey(id)) roots.put(id, e);
        }
        for (var e : roots.values()) {
            CatalogReflection.ids(e).forEach(id -> rootOf.putIfAbsent(id, e));
            names(e);
        }
        roots.forEach(rootOf::put);
        own();
        for (var e : roots.values()) {
            if (e instanceof FlowEntity f) flow(f);
            else if (!OUTSIDE.contains(e.getClass())) uses(e);
        }
    }

    public List<Use> all() {
        return List.copyOf(uses);
    }

    /** The contexts and external systems a rule is about; a service is the contexts it holds. */
    public Set<String> ends(Collection<String> ids) {
        var out = new LinkedHashSet<String>();
        for (var id : ids) {
            switch (roots.get(id)) {
                case BoundedContextEntity c -> out.add(id);
                case ExternalSystemEntity x -> out.add(id);
                case ServiceEntity s -> {
                    if (s.moduleIds() != null) for (var m : s.moduleIds()) if (roots.get(m) instanceof ModuleEntity module && module.boundedContextId() != null) out.add(module.boundedContextId());
                }
                case null, default -> { }
            }
        }
        return out;
    }

    /** Whether a rule can be about it. */
    public boolean isEnd(String id) {
        return roots.get(id) instanceof BoundedContextEntity || roots.get(id) instanceof ExternalSystemEntity || roots.get(id) instanceof ServiceEntity;
    }

    public String name(String id) {
        return names.getOrDefault(id, id);
    }

    // ------------------------------------------------------------------ whose is each thing

    private void own() {
        for (var e : roots.values()) {
            if (e instanceof BoundedContextEntity c) {
                own(c.id(), c.id());
                FutureElements.inside(c).forEach(id -> own(id, c.id()));
            } else if (e instanceof ExternalSystemEntity x) {
                CatalogReflection.ids(x).forEach(id -> own(id, x.id()));
                own(x.gatewayId(), x.id());
            } else if (e instanceof ApiEntity a) {
                own(a.id(), a.publishedByExternalSystemId());
                if (a.implementedByBoundedContextIds() != null) a.implementedByBoundedContextIds().forEach(c -> own(a.id(), c));
            } else if (e instanceof UiEntity u) {
                if (u.boundedContextId() != null) u.pageIds().forEach(p -> own(p, u.boundedContextId()));
            } else if (!(e instanceof ModuleEntity)) {
                own(FutureElements.idOf(e), text(e, "boundedContextId"));
                own(FutureElements.idOf(e), text(e, "ownerBoundedContextId"));
            }
        }
        // whatever nobody claims is of whom it works for
        for (var i = 0; i < 3; i++) {
            for (var e : roots.values()) {
                var id = FutureElements.idOf(e);
                if (owners.containsKey(id)) continue;
                switch (e) {
                    case AggregateEntity a -> like(id, text(a, "parentAggregateId"));
                    case ReadModelEntity r -> like(id, r.aggregateId());
                    case ProjectionEntity p -> like(id, p.readModelId());
                    case PageEntity p -> like(id, p.aggregateId());
                    case ApiEntity a -> {
                        if (a.operations() != null) a.operations().forEach(o -> { own(id, o.targetBoundedContextId()); like(id, o.targetUseCaseId()); });
                    }
                    case ProxyApiEntity p -> like(id, text(p, "targetApiId"));
                    default -> { }
                }
            }
        }
        for (var e : roots.values()) {
            if (e instanceof DomainEventEntity || e instanceof IntegrationEventEntity || e instanceof ApplicationEventEntity) {
                events.computeIfAbsent(name(FutureElements.idOf(e)), k -> new LinkedHashSet<>()).addAll(ownersOf(FutureElements.idOf(e)));
            }
        }
        for (var e : roots.values()) {
            if (!(e instanceof WorkflowEntity w) || owners.containsKey(w.id())) continue;
            for (var trigger : new String[]{w.triggerAggregateId(), w.triggerDomainServiceId(), w.triggerUseCaseId()}) like(w.id(), trigger);
            if (!owners.containsKey(w.id()) && events.containsKey(w.triggerEvent())) events.get(w.triggerEvent()).forEach(o -> own(w.id(), o));
        }
        // an operation of an API is of who answers it
        for (var e : roots.values()) {
            if (!(e instanceof ApiEntity a) || a.publishedByExternalSystemId() != null) continue;
            if (a.operationImplementations() != null) a.operationImplementations().forEach(o -> { own(o.operationId(), o.boundedContextId()); like(o.operationId(), o.useCaseId()); });
            if (a.operations() != null) a.operations().forEach(o -> { own(o.id(), o.targetBoundedContextId()); like(o.id(), o.targetUseCaseId()); like(o.id(), o.targetQueryServiceId()); });
        }
        rootOf.forEach((id, e) -> {
            if (!owners.containsKey(id)) like(id, FutureElements.idOf(e));
        });
    }

    private void own(String id, String owner) {
        if (id != null && owner != null && !owner.isBlank()) owners.computeIfAbsent(id, k -> new LinkedHashSet<>()).add(owner);
    }

    private void like(String id, String other) {
        if (other != null) List.copyOf(ownersOf(other)).forEach(o -> own(id, o));
    }

    private Set<String> ownersOf(String id) {
        return owners.getOrDefault(id, Set.of());
    }

    // ------------------------------------------------------------------ what each thing uses

    private void uses(Object e) {
        var from = ownersOf(FutureElements.idOf(e));
        if (from.isEmpty()) return;
        var references = CatalogReflection.references(e);
        for (var r : references) {
            // a step that names a gateway and its operation makes one call: the operation says which
            if (roots.containsKey(r.id()) && references.stream().anyMatch(o -> !o.id().equals(r.id()) && rootOf.get(o.id()) == roots.get(r.id())
                    && holder(o.path()).equals(holder(r.path())))) continue;
            var field = r.path().substring(r.path().lastIndexOf('.') + 1);
            // the facts of a scenario are test data
            if (field.equals("decisionIds") || field.equals("requirementIds") || r.path().startsWith("scenarios.")) continue;
            add(e, from, ownersOf(r.id()), r.id(), calls(e, r.path(), field, r.id()));
        }
        for (var field : List.of("eventName", "triggerEvent")) {
            var name = text(e, field);
            if (name != null && events.containsKey(name)) add(e, from, events.get(name), name, false);
        }
        shapes(e, e, from, new HashSet<>());
    }

    private static String holder(String path) {
        return path.substring(0, path.lastIndexOf('.') + 1);
    }

    private boolean calls(Object e, String path, String field, String id) {
        if (MENTIONS.contains(field) || path.startsWith("trigger") || path.startsWith("dependsOn") || path.startsWith("cqrs")) return false;
        var target = rootOf.get(id);
        // whatever is asked of a system of others goes through its door, a table that is read included
        if (target instanceof ExternalSystemEntity || target instanceof GatewayEntity || target instanceof ApiEntity) return true;
        return target != null && CALLED.contains(target.getClass()) && !LISTENERS.contains(e.getClass());
    }

    /** The data it carries may point at what is of another. */
    private void shapes(Object e, Object at, Set<String> from, Set<String> seen) {
        for (var r : CatalogReflection.references(at)) {
            if (!(r.path().endsWith("odelId") || r.path().endsWith("mixinModelIds")) || !seen.add(r.id()) || r.path().endsWith("readModelId")) continue;
            var model = roots.get(r.id()) instanceof ModelEntity m ? m : null;
            if (model == null || !ownersOf(model.id()).isEmpty()) continue;
            for (var x : CatalogReflection.references(model)) if (x.path().endsWith("referenceAggregateId")) add(e, from, ownersOf(x.id()), x.id(), false);
            shapes(e, model, from, seen);
        }
    }

    /** The one that hears depends on the one that tells; telling a system of others is calling it. */
    private void flow(FlowEntity f) {
        var source = new LinkedHashSet<String>();
        for (var id : new String[]{f.triggerAggregateId(), f.triggerDomainServiceId(), f.triggerUseCaseId()}) if (id != null) source.addAll(ownersOf(id));
        if (source.isEmpty() && f.triggerEvent() != null) source.addAll(events.getOrDefault(f.triggerEvent(), Set.of()));
        var target = new LinkedHashSet<String>();
        if (f.targetBoundedContextId() != null) target.add(f.targetBoundedContextId());
        else if (f.targetUseCaseId() != null) target.addAll(ownersOf(f.targetUseCaseId()));
        for (var t : target) {
            if (roots.get(t) instanceof ExternalSystemEntity) add(f, source, Set.of(t), t, true);
            else add(f, Set.of(t), source, Objects.requireNonNullElse(f.triggerEvent(), f.triggerAggregateId()), false);
        }
    }

    /** What both have is of the two: using it is not going to the other. */
    private void add(Object e, Set<String> from, Set<String> to, String target, boolean call) {
        if (to.stream().anyMatch(from::contains)) return;
        for (var a : from) for (var b : to) uses.add(new Use(e, a, b, name(target), call));
    }

    private void names(Object node) {
        if (text(node, "id") instanceof String id) names.putIfAbsent(id, text(node, "name") instanceof String n && !n.isBlank() ? n : id);
        for (var c : node.getClass().getRecordComponents()) {
            var value = FutureElements.read(node, c.getName());
            for (var item : value instanceof List<?> l ? l : value == null ? List.of() : List.of(value)) {
                if (item instanceof Record && item.getClass().getPackageName().startsWith("io.mateu.modux")) names(item);
            }
        }
    }

    private static String text(Object e, String field) {
        return FutureElements.read(e, field) instanceof String s && !s.isBlank() ? s : null;
    }
}
