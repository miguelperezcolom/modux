package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ModuleTopology;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ServiceTarget;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;
import java.util.*;

/** Compile explicit ownership and one-hop references. Never infer a relationship from a field name. */
final class PortableStructure {
    // Bound paths and expanded shape independently. A small DAG of reused records
    // can otherwise expand exponentially in the generated SQL, DTOs and schemas.
    private static final int MAX_DEPTH = 6;
    private static final int MAX_NESTED_MEMBERS = 256;
    private int remaining = MAX_NESTED_MEMBERS;
    private final Set<String> entities = new HashSet<>();
    private final Set<String> objects = new HashSet<>();
    private final Set<String> path = new HashSet<>();

    private PortableStructure() {}

    private static void check(boolean ok, String detail) {
        if (!ok) throw new IllegalArgumentException("Portable service: " + detail);
    }

    private static <T> T get(ModelStore store, String id, Class<T> type) {
        check(id != null, "missing " + type.getSimpleName());
        return store.findById(id, type).orElseThrow(() -> new IllegalArgumentException("Portable service: unknown " + id));
    }

    private static Set<String> ids(List<String> list) {
        return list == null ? Set.of() : new HashSet<>(list);
    }

    static List<Map<String, Object>> inputs(ModelStore store, BoundedContextEntity unit, List<ModelFieldEntity> fields) {
        check(ids(unit.aggregateIds()).size() == 1, "expected one aggregate");
        var root = get(store, unit.aggregateIds().getFirst(), AggregateEntity.class);
        var shape = new PortableStructure();
        shape.path.add(root.modelId());
        var result = shape.expand(store, root, fields, 0);
        check(ids(unit.entityIds()).equals(shape.entities) && ids(unit.valueObjectIds()).equals(shape.objects)
                && shape.objects.containsAll(ids(root.valueObjectIds())), "all child entities and record values must belong to this module and be used");
        return result;
    }

    private List<Map<String, Object>> expand(ModelStore store, AggregateEntity root, List<ModelFieldEntity> fields, int depth) {
        var result = new ArrayList<Map<String, Object>>();
        for (var field : fields) {
            // Canonical member order keeps the model fingerprint stable across JVM launches.
            var d = new TreeMap<String, Object>();
            if (field.basicType()) {
                d.putAll(PortableService.describe(List.of(field)).getFirst());
                if (PortableService.text(field.referenceAggregateId())) {
                    check(depth == 0, "references are supported only on root fields");
                    check(!Set.of("id", "commandId", "tenant", "expectedVersion").contains(field.name()), "reference needs a business field");
                    reference(store, root, field.referenceAggregateId(), d);
                    if (field.referenceMaxAgeSeconds() != null)
                        d.put("referenceMaxAgeSeconds", field.referenceMaxAgeSeconds());
                }
            } else {
                check(field.piiClassification() == null || "NONE".equals(field.piiClassification().name()),
                        "classified nested fields are unsupported");
                String model;
                if (PortableService.text(field.entityId())) {
                    var child = get(store, field.entityId(), EntityEntity.class);
                    check(entities.add(child.id()) && root.id().equals(child.parentAggregateId()) && child.isCollection()
                            && child.invariants().isEmpty(), "expected a child collection owned by " + root.name());
                    d.put("type", "children");
                    d.put("entityId", child.id());
                    model = child.modelId();
                } else {
                    var value = get(store, field.valueObjectId(), ValueObjectEntity.class);
                    check("RECORD".equalsIgnoreCase(value.type()) && value.invariants().isEmpty()
                            && value.fieldsJson() == null, "expected a model-backed record value object");
                    objects.add(value.id());
                    d.put("type", "object");
                    d.put("valueObjectId", value.id());
                    model = value.modelId();
                }
                check(path.add(model), "recursive aggregate model " + model);
                check(depth < MAX_DEPTH, "aggregate nesting exceeds " + MAX_DEPTH + " levels");
                var members = PortableService.fields(store, model, true, true);
                remaining -= members.size();
                check(remaining >= 0, "aggregate exceeds " + MAX_NESTED_MEMBERS + " expanded nested fields");
                var shape = expand(store, root, members, depth + 1);
                path.remove(model);
                check(shape.stream().allMatch(m -> "NONE".equals(m.get("classification"))), "classified nested fields are unsupported");
                check(!PortableService.text(field.entityId()) || shape.stream().anyMatch(m -> "id".equals(m.get("name")) && "string".equals(m.get("type"))),
                        "child collection requires a string id");
                d.put("name", field.name());
                d.put("classification", "NONE");
                d.put("required", true);
                d.put("fields", shape);
            }
            result.add(d);
        }
        return List.copyOf(result);
    }

    private static void reference(ModelStore store, AggregateEntity root, String id, Map<String, Object> d) {
        var target = get(store, id, AggregateEntity.class);
        check(!root.id().equals(id) && "STRING".equals(String.valueOf(target.idType())), "expected another STRING aggregate");
        var model = get(store, target.modelId(), ModelEntity.class);
        check(model.fields() != null && model.fields().stream().noneMatch(f -> PortableService.text(f.referenceAggregateId())),
                "only direct references to independent aggregates are supported");
        var modules = store.findAllOfType(ModuleEntity.class);
        var owners = new HashSet<String>();
        for (var context : store.findAllOfType(BoundedContextEntity.class)) {
            if (!ids(context.aggregateIds()).contains(id)) continue;
            for (var module : modules)
                if (context.id().equals(module.boundedContextId()) && ModuleTopology.effectiveElementIds(modules, context, module).contains(id))
                    owners.add(module.id());
        }
        var projects = store.findAllOfType(ProjectEntity.class);
        check(projects.size() == 1, "references require one project");
        var services = store.findAllOfType(ServiceEntity.class).stream()
                .filter(s -> !Collections.disjoint(ids(s.moduleIds()), owners)).toList();
        check(owners.size() == 1 && services.size() == 1, "reference requires a single deployed owner");
        var service = services.getFirst();
        check(PortableDurability.enabled(service) && ServiceTarget.of(service).status() == ServiceTarget.Status.EXPERIMENTAL
                && ids(projects.getFirst().serviceIds()).contains(service.id()),
                "reference must target another durable portable service in the same project");
        var slug = GenerateCodeUseCase.serviceName(service);
        check(slug.matches("[a-z][a-z0-9-]{0,59}"), "invalid referenced service name");
        d.put("referenceNamespace", "mx_" + slug.replace('-', '_'));
        d.put("referenceAggregateId", id);
        d.put("referenceHistory", target.eventSourcingEnabled() || "EVENT_SOURCED".equals(String.valueOf(target.persistenceType())));
    }
}
