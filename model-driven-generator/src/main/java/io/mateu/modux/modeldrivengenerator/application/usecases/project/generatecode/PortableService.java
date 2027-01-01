package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.PiiClassification;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Compile the shared HTTP subset before any backend writes a file. No model expressions become source code. */
record PortableService(String slug, String profile, int port, List<Map<String, Object>> operations) {

    private static boolean present(List<?> list) { return list != null && !list.isEmpty(); }
    static boolean text(String s) { return s != null && !s.isBlank(); }

    private static void require(boolean valid, String owner, String reason) {
        if (!valid) throw new IllegalArgumentException("Portable service " + owner + ": " + reason);
    }

    static PortableService plan(ModelStore store, ServiceEntity service, String slug, List<BoundedContextEntity> units) {
        var durable = PortableDurability.enabled(service);
        var owner = service.id() + " (" + service.targetProfile() + ")";
        require(slug.matches("[a-z][a-z0-9-]*"), owner, "use a portable service name");
        int port = service.port() == null ? 8080 : service.port();
        require(port > 0 && port <= 65535, owner, "invalid port");
        require(!present(service.gatewayIds()) && (durable || !service.outboxEnabled()) && !service.outboxEncryptionEnabled() && !service.kafkaEncryptionEnabled() && !text(service.contextPath())
                && !service.circuitBreakerEnabled() && (durable || !text(service.database())) && !text(service.consumerPactsFrom()), owner, "only standalone HTTP services are supported");
        var ops = new ArrayList<Map<String, Object>>();
        var names = new HashSet<String>();
        var routes = new HashSet<String>();
        for (var unit : units) {
            require((durable || (!present(unit.aggregateIds()) && !present(unit.domainEventIds())
                    && !present(unit.projectionIds()) && !present(unit.sagaIds()) && !present(unit.readModelIds())))
                     && (durable || (!present(unit.entityIds()) && !present(unit.valueObjectIds())))
                    && !present(unit.applicationEventIds())
                    && !present(unit.subscriptionIds()) && !present(unit.scheduledTriggerIds()) && !present(unit.uiAdapterIds())
                    && !present(unit.domainServiceIds()) && !present(unit.decisionIds())
                    && !present(unit.accessPolicies()) && !present(unit.domainPolicies())
                    && !present(unit.invariants()) && !present(unit.bffs()) && !present(unit.acls()) && !text(unit.identityProviderId()),
                    owner, "module " + unit.name() + " requires capabilities outside the portable HTTP subset");
            // elements that point at the module instead of being listed by it: refused too, never dropped in silence
            var outside = new ArrayList<String>();
            store.findAllOfType(QueryServiceEntity.class).stream().filter(q -> unit.id().equals(q.boundedContextId())).forEach(q -> outside.add("query service " + q.name()));
            store.findAllOfType(ReadModelEntity.class).stream().filter(m -> unit.id().equals(m.boundedContextId()) && !(durable && present(unit.readModelIds()) && unit.readModelIds().contains(m.id()))).forEach(m -> outside.add("read model " + m.name()));
            store.findAllOfType(IntegrationEventEntity.class).stream().filter(e -> unit.id().equals(e.boundedContextId())).forEach(e -> outside.add("integration event " + e.name()));
            store.findAllOfType(FeatureSwitchEntity.class).stream().filter(s -> unit.id().equals(s.boundedContextId())).forEach(s -> outside.add("feature switch " + s.name()));
            store.findAllOfType(ContentTypeEntity.class).stream().filter(c -> unit.id().equals(c.boundedContextId())).forEach(c -> outside.add("content type " + c.name()));
            store.findAllOfType(CodeTableEntity.class).stream().filter(c -> unit.id().equals(c.boundedContextId())).forEach(c -> outside.add("code table " + c.name()));
            store.findAllOfType(ApiEntity.class).stream().filter(a -> implementedBy(a, unit.id())).forEach(a -> outside.add("API " + a.name()));
            require(outside.isEmpty(), owner, "module " + unit.name() + " has elements outside the portable HTTP subset: " + String.join(", ", outside));
            if (unit.useCaseIds() == null) continue;
            for (var id : unit.useCaseIds()) {
                var uc = store.findById(id, UseCaseEntity.class).orElseThrow(() -> new IllegalArgumentException("Unknown use case " + id));
                require(uc.aiOperationType() == null && uc.approvalRoleId() == null, id, "AI tools require the Spring Boot target");
                require(text(uc.name()) && uc.name().matches("[A-Z][a-zA-Z0-9]*") && names.add(uc.name().toLowerCase(Locale.ROOT)), id,
                        "choose a unique PascalCase name");
                var route = GenerateCodeUseCase.restPathOf(uc);
                require(GenerateCodeUseCase.apiVersionOf(uc).isPresent()
                        && (uc.restPath() == null || uc.restPath().startsWith("/"))
                        && route.matches("/[a-zA-Z0-9_-]+(/[a-zA-Z0-9_-]+)+") && routes.add(route.toLowerCase(Locale.ROOT)),
                        id, "choose a unique literal REST path");
                ops.add(operation(store, uc, route, service.targetProfile(), durable, unit));
            }
        }
        require(!ops.isEmpty(), owner, "at least one REST operation is required");
        if (durable) {
            var protocol = PortableDurability.compile(store, service, slug, units, ops.getFirst().get("inputs"));
            var operation = new java.util.HashMap<>(ops.getFirst());
            operation.put("durable", protocol);
            if (protocol.containsKey("ruleNames")) {
                operation.put("rule", true);
                operation.put("ruleNames", protocol.get("ruleNames"));
            }
            ops.set(0, Map.copyOf(operation));
        }
        return new PortableService(slug, service.targetProfile(), port, List.copyOf(ops));
    }

    private static boolean implementedBy(ApiEntity api, String contextId) {
        return api.implementedByBoundedContextIds() != null && api.implementedByBoundedContextIds().contains(contextId)
                || api.operations() != null && api.operations().stream().anyMatch(o -> contextId.equals(o.targetBoundedContextId()))
                || api.operationImplementations() != null && api.operationImplementations().stream().anyMatch(i -> contextId.equals(i.boundedContextId()));
    }

    private static void rejectRemoteReference(ModelStore store, String owner, String modelId) {
        if (text(modelId)) store.findById(modelId, ModelEntity.class).map(ModelEntity::fields)
                .ifPresent(fields -> require(fields.stream().noneMatch(f -> f.referenceMaxAgeSeconds() != null),
                        owner, "referenceMaxAgeSeconds requires a portable durable service"));
    }

    static void rejectPortableAccess(ModelStore store, List<BoundedContextEntity> units) {
        for (var unit : units) {
            if (unit.aggregateIds() != null) for (var id : unit.aggregateIds()) {
                store.findById(id, AggregateEntity.class)
                        .ifPresent(aggregate -> rejectRemoteReference(store, id, aggregate.modelId()));
            }
            if (unit.useCaseIds() == null) continue;
            for (var id : unit.useCaseIds()) {
                store.findById(id, UseCaseEntity.class).ifPresent(uc -> {
                    rejectRemoteReference(store, id, uc.inputModelId());
                    require(!Boolean.TRUE.equals(uc.childEdits()), id, "childEdits requires a durable portable service");
                    if (present(uc.allowedScopes()) && uc.allowedScopes().stream().anyMatch(s -> s.startsWith("modux-access:")))
                        throw new IllegalArgumentException("Portable service " + id + ": target cannot enforce modux-access");
                });
            }
        }
    }

    private static Map<String, String> access(UseCaseEntity uc, String profile, List<ModelFieldEntity> inputs) {
        // the permission of a catalog is asked for by the Java services only: never dropped in silence
        require(uc.permissionId() == null || uc.permissionId().isBlank(), uc.id(),
                "permissionId is for the services with locally managed permissions; use a modux-access rule in allowedScopes");
        if (uc.publicAccess()) {
            require(!present(uc.allowedScopes()), uc.id(), "public operations cannot declare scopes");
            return Map.of();
        }
        require(Set.of("python-fastapi", "typescript-fastify", "java-quarkus", "java-micronaut",
                        "csharp-aspnetcore", "rust-axum").contains(profile),
                uc.id(), "this profile cannot generate scoped Modux Access authorization");
        require(present(uc.allowedScopes()) && uc.allowedScopes().size() == 1 && text(uc.allowedScopes().getFirst()), uc.id(),
                "declare publicAccess: true or one supported modux-access permission");
        var parts = uc.allowedScopes().getFirst().split(":", -1);
        require(parts.length == 4 && parts[0].equals("modux-access") && parts[1].matches("[a-z][a-z0-9_-]*")
                && parts[2].matches("[a-z][a-zA-Z0-9_.-]*") && (parts[3].equals("*") ||
                inputs.stream().anyMatch(f -> f.name().equals(parts[3]) && "string".equals(String.valueOf(f.type())))),
                uc.id(), "expected modux-access:context:permission:scopeField or * as the final component");
        return Map.of("context", parts[1], "permission", parts[2], "scopeField", parts[3]);
    }

    private static Map<String, Object> operation(ModelStore store, UseCaseEntity uc, String route, String profile, boolean durable, BoundedContextEntity unit) {
        var id = uc.id();
        require(durable || !Boolean.TRUE.equals(uc.childEdits()), id, "childEdits requires a durable portable service");
        require(uc.exposedAsRest() && !present(uc.allowedRoles())
                && !uc.policy() && (!text(uc.restHttpMethod()) || "POST".equalsIgnoreCase(uc.restHttpMethod())),
                id, "only REST POST operations without role rules are supported");
        require(!uc.exposedAsGrpc() && !uc.exposedAsAsync() && !uc.exposedAsMcp() && !uc.exposedAsUi() && !uc.exposedAsSoap()
                && !uc.cacheable() && (durable || !uc.idempotencyEnabled()) && !uc.rateLimitEnabled() && !uc.notFoundWhenEmpty()
                && !text(uc.transactionBoundary()) && !text(uc.rowActionForAggregateId()) && uc.timeoutMs() == null,
                id, "unsupported transport, policy or runtime behavior");
        require(uc.steps() != null && uc.steps().size() == (durable ? 2 : 1), id, durable ? "a save and a publish step are required" : "one mapping or Custom step is required");
        var step = uc.steps().getFirst();
        boolean custom = !durable && "Custom".equals(String.valueOf(step.type()));
        require((durable || custom || "ApplyModelMapping".equals(String.valueOf(step.type()))) && !text(step.customCodeId())
                && !present(step.publishesEventIds()) && !present(step.readsIds()) && !present(step.changesAggregateIds()),
                id, "only a declarative mapping or a standalone Custom step is supported");
        var in = fields(store, uc.inputModelId(), true, durable);
        var out = fields(store, uc.outputModelId(), false, false);
        require(!durable || in.stream().allMatch(f -> classification(f) == PiiClassification.NONE),
                id, "durable inputs must be unclassified");
        require(!uc.publicAccess() || out.stream().allMatch(f -> classification(f) == PiiClassification.NONE),
                id, "classified response fields require a permission-protected operation");
        var operation = new java.util.HashMap<>(Map.<String, Object>of("name", uc.name(), "route", route, "custom", custom,
                "inputs", durable ? PortableStructure.inputs(store, unit, in) : describe(in), "outputs", describe(out),
                "intent", step.intent() == null ? "" : step.intent(),
                "bindings", custom || durable ? List.of() : bindings(store, uc, step, in, out)));
        var policy = access(uc, profile, in);
        if (!policy.isEmpty()) operation.put("access", policy);
        return Map.copyOf(operation);
    }

    private static PiiClassification classification(ModelFieldEntity field) {
        return field.piiClassification() == null ? PiiClassification.NONE : field.piiClassification();
    }

    static List<Map<String, Object>> describe(List<ModelFieldEntity> fields) {
        return fields.stream().map(f -> Map.<String, Object>of("name", f.name(), "type", f.type().name(),
                "required", true, "classification", classification(f).name())).toList();
    }

    static List<ModelFieldEntity> fields(ModelStore store, String id, boolean input, boolean structured) {
        require(text(id), "operation", "input and output model IDs are required");
        var model = store.findById(id, ModelEntity.class).orElseThrow(() -> new IllegalArgumentException("Unknown model " + id));
        require(present(model.fields()) && !present(model.validations()) && !present(model.mixinModelIds()), id,
                "use a non-empty model without mixins or cross-field validations");
        var names = new HashSet<String>();
        for (var field : model.fields()) {
            var name = field.name();
            require(text(name) && name.matches("[a-z][a-zA-Z0-9]*") && names.add(name.toLowerCase(Locale.ROOT))
                    && !javax.lang.model.SourceVersion.isKeyword(name) && !Set.of("getClass", "hashCode", "toString", "clone",
                    "notify", "notifyAll", "wait", "finalize", "constructor", "prototype", "modelConfig").contains(name),
                    id, "invalid or colliding field name " + name);
            var age = field.referenceMaxAgeSeconds();
            require(age == null || (structured && input && field.basicType() && text(field.referenceAggregateId())
                    && age >= 1 && age <= 3600), id, "referenceMaxAgeSeconds requires a durable aggregate reference and a value in 1..3600");
            if (structured && !field.basicType()) {
                boolean child = text(field.entityId()) && !text(field.valueObjectId()) && Boolean.TRUE.equals(field.collection());
                boolean record = text(field.valueObjectId()) && !text(field.entityId()) && !Boolean.TRUE.equals(field.collection());
                require((child || record) && !field.isEnum() && !text(field.modelId()) && !text(field.enumId())
                        && !text(field.systemValue()) && !text(field.referenceAggregateId()) && !text(field.requiredWhen())
                        && !text(field.visibleWhen()) && !text(field.computed()) && field.numbering() == null
                        && !Boolean.TRUE.equals(field.readOnly()) && !present(field.validations()), id, "unsupported structure " + name);
                continue;
            }
            require(field.basicType() && !field.isEnum() && !Boolean.TRUE.equals(field.collection())
                    && !text(field.valueObjectId()) && !text(field.entityId()) && !text(field.modelId()) && !text(field.enumId())
                    && !text(field.systemValue()) && (!text(field.referenceAggregateId()) || (structured && "string".equals(String.valueOf(field.type())))) && !text(field.requiredWhen())
                    && !text(field.visibleWhen()) && !text(field.computed()) && field.numbering() == null && !Boolean.TRUE.equals(field.readOnly())
                    && Set.of("string", "integer", "bool").contains(String.valueOf(field.type())), id, "unsupported field " + name);
            var expected = "string".equals(field.type().name()) ? "NotBlank" : "NotNull";
            require(input ? present(field.validations()) && field.validations().stream().allMatch(v -> expected.equals(String.valueOf(v.type())))
                    : !present(field.validations()), id, input ? name + " requires " + expected + " only" : "output validations are unsupported");
        }
        return model.fields();
    }

    private static List<Map<String, Object>> bindings(ModelStore store, UseCaseEntity uc, UseCaseStepEntity step,
                                                      List<ModelFieldEntity> in, List<ModelFieldEntity> out) {
        var id = uc.id();
        require(text(step.modelMappingId()), id, "missing mapping ID");
        var mapping = store.findById(step.modelMappingId(), ModelMappingEntity.class)
                .orElseThrow(() -> new IllegalArgumentException("Unknown mapping " + step.modelMappingId()));
        require(!mapping.hasCustomPart() && !text(mapping.customCodeId()) && uc.inputModelId().equals(mapping.sourceModelId())
                && uc.outputModelId().equals(mapping.targetModelId()) && present(mapping.rules()) && mapping.rules().size() == out.size(),
                id, "the mapping must cover exactly the output model");
        var result = new ArrayList<Map<String, Object>>();
        for (var target : out) {
            var rule = mapping.rules().stream().filter(r -> target.id().equals(r.targetFieldId())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Missing binding for " + target.name()));
            // The visual editor stores a template's source in the placeholder. A direct
            // mapping still requires an explicit source, and an explicit ID always wins.
            var source = bindingSource(id, in, rule, target.name());
            // A literal prefix or suffix does not anonymize the source.
            require(switch (classification(source)) {
                case NONE -> true;
                case PII -> classification(target) != PiiClassification.NONE;
                case SENSITIVE -> classification(target) == PiiClassification.SENSITIVE;
            }, id, "mapping must preserve the data classification of " + source.name());
            require(source.type() == target.type() && !text(rule.sourcePath()) && !text(rule.targetPath()), id, "expected matching scalar fields");
            String prefix = "", suffix = "";
            if (present(rule.expressions())) {
                var expr = rule.expressions().getFirst();
                var token = "{" + source.name() + "}";
                var value = expr.argument();
                require(rule.expressions().size() == 1 && expr.transform() == MappingTransform.TEMPLATE
                        && !text(expr.inputExpression()) && !text(expr.outputExpression()) && "string".equals(source.type().name())
                        && value != null && value.contains(token) && value.indexOf(token) == value.lastIndexOf(token)
                        && !value.replace(token, "").matches("(?s).*[{}].*") && value.chars().noneMatch(Character::isISOControl),
                        id, "expected a single TEMPLATE placeholder for " + source.name());
                prefix = value.substring(0, value.indexOf(token));
                suffix = value.substring(value.indexOf(token) + token.length());
            }
            result.add(Map.of("source", source.name(), "target", target.name(), "template", present(rule.expressions()),
                    "prefix", prefix, "suffix", suffix));
        }
        return result;
    }

    private static ModelFieldEntity bindingSource(String owner, List<ModelFieldEntity> inputs,
                                                   ModelMappingRuleEntity rule, String target) {
        if (text(rule.sourceFieldId())) {
            return inputs.stream().filter(f -> f.id().equals(rule.sourceFieldId())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown source field for " + target));
        }
        require(present(rule.expressions()) && rule.expressions().size() == 1
                && rule.expressions().getFirst().transform() == MappingTransform.TEMPLATE,
                owner, "missing input for " + target);
        var template = rule.expressions().getFirst().argument();
        if (template != null) {
            for (var field : inputs) {
                if (template.contains("{" + field.name() + "}")) return field;
            }
        }
        throw new IllegalArgumentException("Portable service " + owner + ": no matching placeholder for " + target);
    }
}
