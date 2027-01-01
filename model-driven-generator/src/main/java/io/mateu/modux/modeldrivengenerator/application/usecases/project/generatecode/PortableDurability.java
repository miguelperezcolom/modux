package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** One explicit PostgreSQL protocol shared by the generated HTTP backends. No runtime model interpreter. */
final class PortableDurability {
    private PortableDurability() {}

    static boolean enabled(ServiceEntity service) {
        return "postgresql".equalsIgnoreCase(service.database()) && service.outboxEnabled();
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new IllegalArgumentException("Portable service with PostgreSQL: " + why);
    }

    private static boolean empty(List<?> list) { return list == null || list.isEmpty(); }
    private static boolean size(List<?> list, int n) { return list != null && list.size() == n; }
    private static <T> T one(ModelStore store, List<String> ids, Class<T> type) {
        check(size(ids, 1), "expected exactly one " + type.getSimpleName());
        return store.findById(ids.getFirst(), type).orElseThrow(() ->
                new IllegalArgumentException("Portable service: missing " + type.getSimpleName()));
    }

    static Map<String, Object> compile(ModelStore store, ServiceEntity service, String slug,
                                       List<BoundedContextEntity> units, Object inputs) {
        check(slug.matches("[a-z][a-z0-9-]{0,59}"), "use a service slug of at most 60 characters");
        check(units.size() == 1 && service.outboxTableName() == null && service.dbMigrationTool() == null,
                "one module with the standard outbox and a separately installed SQL script is required");
        var projects = store.findAllOfType(ProjectEntity.class);
        check(projects.size() == 1, "use a single project");
        var project = projects.getFirst();
        var tenancy = store.findById(DeploymentEntity.idFor(project.id()), DeploymentEntity.class)
                .map(DeploymentEntity::tenancyStrategy).orElse(project.tenancyStrategy());
        boolean isolated = "DATABASE_PER_TENANT".equals(String.valueOf(tenancy));
        check((isolated || "NONE".equals(String.valueOf(tenancy))) && project.scope() == null
                && project.authorization() == null && (project.eventFormat() == null || "JSON".equals(project.eventFormat())),
                "declare tenancyStrategy NONE or DATABASE_PER_TENANT, JSON events and no managed permissions");
        var unit = units.getFirst();
        var command = one(store, unit.useCaseIds(), UseCaseEntity.class);
        var aggregate = one(store, unit.aggregateIds(), AggregateEntity.class);
        var model = aggregate.modelId();
        var history = "EVENT_SOURCED".equals(String.valueOf(aggregate.persistenceType()));
        check(aggregate.persistenceType() == null || history, "only EVENT_SOURCED is supported as an explicit persistence type");
        history |= aggregate.eventSourcingEnabled();
        var frequency = aggregate.snapshotFrequency();
        check(frequency == null || (history && frequency > 0),
                "snapshotFrequency requires event sourcing and a positive version interval");
        check(model != null && model.equals(command.inputModelId()) && aggregate.optimisticLockingEnabled()
                && "STRING".equals(String.valueOf(aggregate.idType())) && "STORED_PROCEDURE".equals(aggregate.dataAccess())
                && aggregate.tableSchema() == null && aggregate.tableName() == null
                && !aggregate.audited() && aggregate.lifecycle() == null
                && empty(aggregate.operations()) && empty(aggregate.uniqueKeys())
                && aggregate.permissions() == null && aggregate.deletion() == null,
                "use a plain STRING aggregate with optimistic locking, STORED_PROCEDURE and the command model");
        check(isolated ? !command.publicAccess() && size(command.allowedScopes(), 1)
                        && command.allowedScopes().getFirst().endsWith(":tenant") : command.publicAccess(),
                "DATABASE_PER_TENANT requires a Modux Access rule scoped to tenant. NONE requires a public command");
        check(command.idempotencyEnabled() && "commandId".equals(command.idempotencyKeyField())
                && command.confirm() == null && empty(command.decisionIds()) && size(command.steps(), 2), "expected a command idempotent on commandId with two steps");
        var save = command.steps().getFirst();
        var publish = command.steps().getLast();
        check("SaveAggregate".equals(String.valueOf(save.type())) && aggregate.id().equals(save.aggregateId())
                && "PublishDomainEvent".equals(String.valueOf(publish.type())) && publish.domainEventId() != null
                && save.domainEventId() == null && publish.aggregateId() == null,
                "save the aggregate then publish its saved event");
        for (var step : command.steps()) {
            check(step.customCodeId() == null && step.modelMappingId() == null && step.operationId() == null
                    && step.gatewayId() == null && step.gatewayOperationId() == null && step.useCaseId() == null
                    && step.queryServiceId() == null && step.queryOperationId() == null && step.applicationEventId() == null
                    && step.externalUseCaseId() == null && step.domainServiceId() == null && step.as() == null
                    && empty(step.changesAggregateIds()) && empty(step.readsIds()) && empty(step.publishesEventIds()),
                    "additional step behavior is unsupported");
        }
        var saga = one(store, unit.sagaIds(), SagaEntity.class);
        check(saga.persistenceEnabled() && List.of(publish.domainEventId()).equals(saga.triggeringEventIds())
                && size(saga.steps(), 3) && saga.timeoutMs() == null && saga.compensationTimeoutMs() == null
                && saga.maxRetries() == null && saga.retryBackoffMs() == null && saga.deadLetterQueue() == null
                && saga.defaultMaxStepExecutions() == null, "expected a persisted request, completion and compensation saga");
        var request = saga.steps().getFirst();
        var complete = saga.steps().get(1);
        var undo = saga.steps().getLast();
        check(undo.id() != null && undo.id().equals(request.compensatingStepId()) && complete.compensatingStepId() == null
                && undo.compensatingStepId() == null && saga.steps().stream().map(SagaStepEntity::id).distinct().count() == 3
                && saga.steps().stream().allMatch(s -> s.id() != null && s.domainEventId() != null
                    && "PublishDomainEvent".equals(String.valueOf(s.type())) && s.maxSuccessfulExecutions() == null
                    && s.aggregateId() == null && s.operationId() == null && s.gatewayId() == null
                    && s.gatewayOperationId() == null && s.useCaseId() == null && s.modelMappingId() == null),
                "publish three distinct events and link the first step to its compensation");
        var ids = List.of(publish.domainEventId(), request.domainEventId(), complete.domainEventId(), undo.domainEventId());
        check(size(unit.domainEventIds(), 4) && ids.stream().distinct().count() == 4 && unit.domainEventIds().containsAll(ids),
                "declare exactly four distinct domain events in this module");
        var events = ids.stream().map(id -> one(store, List.of(id), DomainEventEntity.class)).toList();
        var version = events.getFirst().schemaVersion();
        check(version != null && version.matches("[1-9][0-9]{0,9}") && Long.parseLong(version) <= Integer.MAX_VALUE
                && events.stream().map(DomainEventEntity::name).distinct().count() == 4, "use distinct event names and a positive 32-bit schema version");
        for (var e : events) {
            check(e.name() != null && e.name().matches("[A-Z][A-Za-z0-9]*") && model.equals(e.modelId())
                    && version.equals(e.schemaVersion()) && e.replayable() && !e.publishAsIntegrationEvent()
                    && e.integrationModelId() == null && e.deadLetterQueueName() == null
                    && e.topicName() == null && e.routingKeyField() == null && e.retentionMs() == null
                    && (e.serializationFormat() == null || "JSON".equals(e.serializationFormat()))
                    && !e.deadLetterQueueEnabled() && e.maxDeliveryAttempts() == null && e.partitions() == null
                    && e.compressionType() == null && e.sunsetDate() == null,
                    "use replayable PascalCase JSON events with the same model and version, without broker settings");
        }
        var read = one(store, unit.readModelIds(), ReadModelEntity.class);
        var projection = one(store, unit.projectionIds(), ProjectionEntity.class);
        check(unit.id().equals(read.boundedContextId()) && model.equals(read.modelId()) && read.aggregateId() == null
                && "Relational".equals(String.valueOf(read.storageType())) && "Eventual".equals(String.valueOf(read.consistency()))
                && read.id().equals(projection.readModelId()) && "REPLAY".equals(projection.rebuildStrategy())
                && projection.sourceAggregateId() == null && projection.sourceExternalTableId() == null
                && projection.sourceExternalUseCaseId() == null && projection.counter() == null && projection.modelMappingId() == null
                && projection.errorHandlingStrategy() == null && projection.maxRetries() == null && !projection.snapshotEnabled() && projection.snapshotFrequency() == null
                && size(projection.handlers(), 2) && projection.handlers().stream().allMatch(h ->
                    "Upsert".equals(String.valueOf(h.type())) && h.modelMappingId() == null)
                && projection.handlers().stream().map(ProjectionEventHandlerEntity::domainEventId).toList()
                    .containsAll(List.of(ids.getFirst(), ids.getLast())),
                "use an eventual relational read model with REPLAY and Upsert handlers for save and compensation");
        var fields = new TreeMap<String, String>();
        for (var field : one(store, List.of(model), ModelEntity.class).fields()) {
            fields.put(field.name(), field.basicType() ? String.valueOf(field.type()) : "structure");
        }
        check("string".equals(fields.get("id")) && "string".equals(fields.get("commandId"))
                && "integer".equals(fields.get("expectedVersion")), "expected id, commandId and expectedVersion");
        var receipt = one(store, List.of(command.outputModelId()), ModelEntity.class);
        var output = new TreeMap<String, String>();
        for (var field : receipt.fields()) output.put(field.name(), String.valueOf(field.type()));
        check(output.equals(Map.of("id", "string", "version", "integer", "status", "string")), "invalid receipt fields");
        var namespace = "mx_" + slug.replace('-', '_');
        var contract = List.of(history ? "portable-history-v1" : "portable-v1", namespace, project.id(), unit.id(), aggregate.id(), command.id(), model,
                saga.id(), read.id(), projection.id(), ids, events.stream().map(DomainEventEntity::name).toList(), version, fields);
        var protocol = new HashMap<String, Object>(Map.of("namespace", namespace, "saved", events.get(0).name(), "requested", events.get(1).name(),
                "completed", events.get(2).name(), "compensated", events.get(3).name(), "version", version,
                "contract", fingerprint(contract)));
        if (isolated) {
            protocol.put("tenancy", "DATABASE_PER_TENANT");
            protocol.put("contract", fingerprint(List.of("database-per-tenant-v1", contract, command.allowedScopes())));
        }
        if (fields.containsValue("structure") || one(store, List.of(model), ModelEntity.class).fields().stream()
                .anyMatch(f -> PortableService.text(f.referenceAggregateId()))) {
            protocol.put("contract", fingerprint(List.of("aggregate-structure-v1", protocol.get("contract"), inputs)));
        }
        var declarative = new java.util.ArrayList<InvariantEntity>();
        var custom = new TreeMap<String,List<String>>();
        if (!empty(aggregate.invariants())) for (var invariant : aggregate.invariants()) {
            check(invariant != null && !empty(invariant.conditions()), "unsupported aggregate invariant: empty invariant");
            var comparisons = new java.util.ArrayList<InvariantConditionEntity>();
            for (var condition : invariant.conditions()) {
                check(condition != null, "unsupported aggregate invariant: empty condition");
                if (!condition.custom()) {
                    comparisons.add(condition);
                    continue;
                }
                check(condition.id() != null && condition.id().matches("[A-Za-z][A-Za-z0-9_-]{0,80}")
                        && !custom.containsKey(condition.id()) && custom.size() < 64
                        && (condition.expression() == null || condition.expression().isBlank())
                        && condition.description() != null && !condition.description().isBlank(),
                        "unsupported aggregate invariant: custom conditions require unique safe IDs, a description and no executable expression");
                custom.put(condition.id(), List.of(String.valueOf(invariant.id()), condition.description()));
            }
            if (!comparisons.isEmpty()) declarative.add(new InvariantEntity(invariant.id(), invariant.name(), comparisons, invariant.projectId()));
        }
        if (!custom.isEmpty()) {
            protocol.put("ruleNames", List.copyOf(custom.keySet()));
            protocol.put("contract", fingerprint(List.of("aggregate-rules-v1", protocol.get("contract"), custom)));
        }
        var invariants = PortableInvariants.compile(declarative, fields);
        if (!invariants.isEmpty()) {
            protocol.put("invariants", invariants);
            protocol.put("contract", fingerprint(List.of("integer-invariants-v1", protocol.get("contract"), invariants)));
        }
        if (history) {
            protocol.put("persistence", "EVENT_SOURCED");
            if (frequency != null) protocol.put("snapshotFrequency", frequency.toString());
        }
        if (Boolean.TRUE.equals(command.childEdits())) {
            var shape = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(inputs);
            check(shape.findValuesAsText("type").contains("children"), "childEdits requires an owned collection");
            protocol.put("childEdits", true);
            protocol.put("contract", fingerprint(List.of("child-edits-v1", protocol.get("contract"))));
        }
        return java.util.Collections.unmodifiableMap(new TreeMap<>(protocol));
    }

    private static String fingerprint(List<?> contract) {
        try {
            var bytes = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(contract);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }
}
