package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

@lombok.Builder(toBuilder = true)
public record UseCaseEntity(
        String id,
        String name,
        boolean exposedAsRest,
        boolean exposedAsGrpc,
        boolean exposedAsMcp,
        boolean exposedAsAsync,
        boolean exposedAsUi,
        String inputModelId,
        String outputModelId,
        List<UseCaseStepEntity> steps,
        List<String> allowedRoles,
        List<String> allowedScopes,
        String apiVersion,
        String mcpDescription,
        String restHttpMethod,
        String restPath,
        Integer asyncRetryCount,
        String asyncDeadLetterQueue,
        String asyncOrderingKey,
        String asyncTopicName,
        String asyncConsumerGroup,
        boolean cacheable,
        Integer cacheTtlSeconds,
        Long timeoutMs,
        String transactionBoundary,
        boolean idempotencyEnabled,
        String idempotencyKeyField,
        boolean rateLimitEnabled,
        Integer rateLimitRequestsPerSecond,
        String grpcServiceName,
        String grpcMethodName,
        /** Architecture decisions (ADRs) this use case traces back to. */
        List<String> decisionIds,
        /**
         * A policy: reaction/automation logic with the SHAPE of a use case but that does
         * not express a business case — it exists to react to events (the lilac sticky in
         * an EventStorming). Policies stay out of business catalogs and UI derivations.
         */
        boolean policy,
        /** Optional human title for UIs and catalogs; falls back to the name. */
        String title,
        /**
         * When set, the use case surfaces as a per-row action on that aggregate's generated
         * CRUD listing (its command takes the row id). E.g. RelanzarCompra on CompraHotel.
         */
        String rowActionForAggregateId
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** Free-text description — shown on hover in the editor, edited in the ficha. */
        String description,
        /**
         * The Mateu page template its screen is (DASHBOARD, TODO_LIST, CALENDAR, SMART_SEARCH,
         * ITEM_OVERVIEW); none = the plain form that runs it. The choice per screen is the
         * designer's, as Mateu asks: from what the user does there to the template.
         */
        String pageTemplate,
        /**
         * Which output fields play each part of the template: items (the list), id, title,
         * caption, group (a to-do list's buckets), date and endDate (a calendar's events),
         * chartLabel and chartValue (a dashboard chart of the items).
         */
        java.util.Map<String, String> templateFields,
        /** The use case whose page an item opens (an ITEM_OVERVIEW that takes the item's id). */
        String itemUseCaseId,
        /** Also a SOAP operation: the module's WSDL at /ws/{module}.wsdl, same use case as its REST endpoint. */
        boolean exposedAsSoap,
        /**
         * A lookup: an answer with nothing in it (no result, every field empty) is a 404 — «it is not
         * there» — so a workflow step can take its whenNotFound way (look it up; not there, create it).
         */
        boolean notFoundWhenEmpty,
        /** What it must do in concrete cases, in plain words: each one is a test of the custom zone. */
        List<UseCaseScenarioEntity> scenarios,
        /**
         * Callable without signing in: its REST endpoint is let through the service's security with
         * no authentication. Off by default — every other endpoint needs a signed-in caller (and its
         * allowedRoles, when it lists any). Declare it only for what really is public.
         */
        boolean publicAccess,
        /** With locally managed permissions, the one it asks for: on its screen, its buttons and its API alike. */
        String permissionId,
        /** As a row action (rowActionForAggregateId), what is asked before running it; none = it runs at once. */
        String confirm,
        /** Explicit AI contract for the generated REST tool. Omitted on legacy use cases. */
        AiOperationType aiOperationType,
        /** Optional second-person approval. References an authenticated role in the same project. */
        String approvalRoleId,
        /** FUTURE: planned, not there yet, nothing is generated for it. DEPRECATED: on its way out, generated and marked. */
        ElementState state,
        /** The day it stops being served (ISO date). It is on its way out from the moment it has one. */
        String sunsetDate,
        /** Opt in to ID-addressed PATCH operations on owned collections in durable portable services. */
        Boolean childEdits
) implements Identifiable {

    /** Backward-compatible constructor (pre-childEdits callers). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc, boolean exposedAsMcp,
            boolean exposedAsAsync, boolean exposedAsUi, String inputModelId, String outputModelId,
            List<UseCaseStepEntity> steps, List<String> allowedRoles, List<String> allowedScopes,
            String apiVersion, String mcpDescription, String restHttpMethod, String restPath,
            Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
            String asyncTopicName, String asyncConsumerGroup, boolean cacheable, Integer cacheTtlSeconds,
            Long timeoutMs, String transactionBoundary, boolean idempotencyEnabled, String idempotencyKeyField,
            boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond, String grpcServiceName,
            String grpcMethodName, List<String> decisionIds, boolean policy, String title,
            String rowActionForAggregateId, String projectId, String description, String pageTemplate,
            java.util.Map<String, String> templateFields, String itemUseCaseId, boolean exposedAsSoap,
            boolean notFoundWhenEmpty, List<UseCaseScenarioEntity> scenarios, boolean publicAccess,
            String permissionId, String confirm, AiOperationType aiOperationType, String approvalRoleId,
            ElementState state, String sunsetDate) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion, mcpDescription,
                restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue, asyncOrderingKey,
                asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds, timeoutMs, transactionBoundary,
                idempotencyEnabled, idempotencyKeyField, rateLimitEnabled, rateLimitRequestsPerSecond,
                grpcServiceName, grpcMethodName, decisionIds, policy, title, rowActionForAggregateId,
                projectId, description, pageTemplate, templateFields, itemUseCaseId, exposedAsSoap,
                notFoundWhenEmpty, scenarios, publicAccess, permissionId, confirm, aiOperationType,
                approvalRoleId, state, sunsetDate, null);
    }

    /** Backward-compatible constructor (pre-state callers). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc, boolean exposedAsMcp,
            boolean exposedAsAsync, boolean exposedAsUi, String inputModelId, String outputModelId,
            List<UseCaseStepEntity> steps, List<String> allowedRoles, List<String> allowedScopes,
            String apiVersion, String mcpDescription, String restHttpMethod, String restPath,
            Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
            String asyncTopicName, String asyncConsumerGroup, boolean cacheable, Integer cacheTtlSeconds,
            Long timeoutMs, String transactionBoundary, boolean idempotencyEnabled, String idempotencyKeyField,
            boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond, String grpcServiceName,
            String grpcMethodName, List<String> decisionIds, boolean policy, String title,
            String rowActionForAggregateId, String projectId, String description, String pageTemplate,
            java.util.Map<String, String> templateFields, String itemUseCaseId, boolean exposedAsSoap,
            boolean notFoundWhenEmpty, List<UseCaseScenarioEntity> scenarios, boolean publicAccess,
            String permissionId, String confirm, AiOperationType aiOperationType, String approvalRoleId) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion, mcpDescription,
                restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue, asyncOrderingKey,
                asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds, timeoutMs, transactionBoundary,
                idempotencyEnabled, idempotencyKeyField, rateLimitEnabled, rateLimitRequestsPerSecond,
                grpcServiceName, grpcMethodName, decisionIds, policy, title, rowActionForAggregateId,
                projectId, description, pageTemplate, templateFields, itemUseCaseId, exposedAsSoap,
                notFoundWhenEmpty, scenarios, publicAccess, permissionId, confirm, aiOperationType,
                approvalRoleId, null, null);
    }
    public enum AiOperationType { QUERY, COMMAND }

    /** Backward-compatible constructor (pre-permissionId callers). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc, boolean exposedAsMcp, boolean
            exposedAsAsync, boolean exposedAsUi, String inputModelId, String outputModelId,
            List<UseCaseStepEntity> steps, List<String> allowedRoles, List<String> allowedScopes, String
            apiVersion, String mcpDescription, String restHttpMethod, String restPath, Integer asyncRetryCount,
            String asyncDeadLetterQueue, String asyncOrderingKey, String asyncTopicName, String
            asyncConsumerGroup, boolean cacheable, Integer cacheTtlSeconds, Long timeoutMs, String
            transactionBoundary, boolean idempotencyEnabled, String idempotencyKeyField, boolean
            rateLimitEnabled, Integer rateLimitRequestsPerSecond, String grpcServiceName, String grpcMethodName,
            List<String> decisionIds, boolean policy, String title, String rowActionForAggregateId, String
            projectId, String description, String pageTemplate, java.util.Map<String, String> templateFields,
            String itemUseCaseId, boolean exposedAsSoap, boolean notFoundWhenEmpty, List<UseCaseScenarioEntity>
            scenarios, boolean publicAccess) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi, inputModelId,
                outputModelId, steps, allowedRoles, allowedScopes, apiVersion, mcpDescription, restHttpMethod,
                restPath, asyncRetryCount, asyncDeadLetterQueue, asyncOrderingKey, asyncTopicName,
                asyncConsumerGroup, cacheable, cacheTtlSeconds, timeoutMs, transactionBoundary, idempotencyEnabled,
                idempotencyKeyField, rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                decisionIds, policy, title, rowActionForAggregateId, projectId, description, pageTemplate,
                templateFields, itemUseCaseId, exposedAsSoap, notFoundWhenEmpty, scenarios, publicAccess, null, null, null, null);
    }

    /** Backward-compatible constructor (pre-publicAccess callers and stores). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc,
                         boolean exposedAsMcp, boolean exposedAsAsync, boolean exposedAsUi,
                         String inputModelId, String outputModelId, List<UseCaseStepEntity> steps,
                         List<String> allowedRoles, List<String> allowedScopes, String apiVersion,
                         String mcpDescription, String restHttpMethod, String restPath,
                         Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
                         String asyncTopicName, String asyncConsumerGroup, boolean cacheable,
                         Integer cacheTtlSeconds, Long timeoutMs, String transactionBoundary,
                         boolean idempotencyEnabled, String idempotencyKeyField,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond,
                         String grpcServiceName, String grpcMethodName, List<String> decisionIds,
                         boolean policy, String title, String rowActionForAggregateId, String projectId,
                         String description, String pageTemplate, java.util.Map<String, String> templateFields,
                         String itemUseCaseId, boolean exposedAsSoap, boolean notFoundWhenEmpty,
                         List<UseCaseScenarioEntity> scenarios) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion,
                mcpDescription, restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue,
                asyncOrderingKey, asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds,
                timeoutMs, transactionBoundary, idempotencyEnabled, idempotencyKeyField,
                rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                decisionIds, policy, title, rowActionForAggregateId, projectId, description,
                pageTemplate, templateFields, itemUseCaseId, exposedAsSoap, notFoundWhenEmpty, scenarios, false);
    }

    /** Backward-compatible constructor (pre-scenarios callers and stores). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc,
                         boolean exposedAsMcp, boolean exposedAsAsync, boolean exposedAsUi,
                         String inputModelId, String outputModelId, List<UseCaseStepEntity> steps,
                         List<String> allowedRoles, List<String> allowedScopes, String apiVersion,
                         String mcpDescription, String restHttpMethod, String restPath,
                         Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
                         String asyncTopicName, String asyncConsumerGroup, boolean cacheable,
                         Integer cacheTtlSeconds, Long timeoutMs, String transactionBoundary,
                         boolean idempotencyEnabled, String idempotencyKeyField,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond,
                         String grpcServiceName, String grpcMethodName, List<String> decisionIds,
                         boolean policy, String title, String rowActionForAggregateId, String projectId,
                         String description, String pageTemplate, java.util.Map<String, String> templateFields,
                         String itemUseCaseId, boolean exposedAsSoap, boolean notFoundWhenEmpty) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion,
                mcpDescription, restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue,
                asyncOrderingKey, asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds,
                timeoutMs, transactionBoundary, idempotencyEnabled, idempotencyKeyField,
                rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                decisionIds, policy, title, rowActionForAggregateId, projectId, description,
                pageTemplate, templateFields, itemUseCaseId, exposedAsSoap, notFoundWhenEmpty, null, false);
    }

    /** Backward-compatible constructor (pre-notFoundWhenEmpty callers and stores). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc,
                         boolean exposedAsMcp, boolean exposedAsAsync, boolean exposedAsUi,
                         String inputModelId, String outputModelId, List<UseCaseStepEntity> steps,
                         List<String> allowedRoles, List<String> allowedScopes, String apiVersion,
                         String mcpDescription, String restHttpMethod, String restPath,
                         Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
                         String asyncTopicName, String asyncConsumerGroup, boolean cacheable,
                         Integer cacheTtlSeconds, Long timeoutMs, String transactionBoundary,
                         boolean idempotencyEnabled, String idempotencyKeyField,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond,
                         String grpcServiceName, String grpcMethodName, List<String> decisionIds,
                         boolean policy, String title, String rowActionForAggregateId, String projectId,
                         String description, String pageTemplate, java.util.Map<String, String> templateFields,
                         String itemUseCaseId, boolean exposedAsSoap) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion,
                mcpDescription, restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue,
                asyncOrderingKey, asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds,
                timeoutMs, transactionBoundary, idempotencyEnabled, idempotencyKeyField,
                rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                decisionIds, policy, title, rowActionForAggregateId, projectId, description,
                pageTemplate, templateFields, itemUseCaseId, exposedAsSoap, false, null, false);
    }

    /** Backward-compatible constructor (pre-exposedAsSoap callers and stores). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc,
                         boolean exposedAsMcp, boolean exposedAsAsync, boolean exposedAsUi,
                         String inputModelId, String outputModelId, List<UseCaseStepEntity> steps,
                         List<String> allowedRoles, List<String> allowedScopes, String apiVersion,
                         String mcpDescription, String restHttpMethod, String restPath,
                         Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
                         String asyncTopicName, String asyncConsumerGroup, boolean cacheable,
                         Integer cacheTtlSeconds, Long timeoutMs, String transactionBoundary,
                         boolean idempotencyEnabled, String idempotencyKeyField,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond,
                         String grpcServiceName, String grpcMethodName, List<String> decisionIds,
                         boolean policy, String title, String rowActionForAggregateId, String projectId,
                         String description, String pageTemplate, java.util.Map<String, String> templateFields,
                         String itemUseCaseId) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion,
                mcpDescription, restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue,
                asyncOrderingKey, asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds,
                timeoutMs, transactionBoundary, idempotencyEnabled, idempotencyKeyField,
                rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                decisionIds, policy, title, rowActionForAggregateId, projectId, description,
                pageTemplate, templateFields, itemUseCaseId, false);
    }

    /** Backward-compatible constructor (pre-pageTemplate callers and stores). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc,
                         boolean exposedAsMcp, boolean exposedAsAsync, boolean exposedAsUi,
                         String inputModelId, String outputModelId, List<UseCaseStepEntity> steps,
                         List<String> allowedRoles, List<String> allowedScopes, String apiVersion,
                         String mcpDescription, String restHttpMethod, String restPath,
                         Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
                         String asyncTopicName, String asyncConsumerGroup, boolean cacheable,
                         Integer cacheTtlSeconds, Long timeoutMs, String transactionBoundary,
                         boolean idempotencyEnabled, String idempotencyKeyField,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond,
                         String grpcServiceName, String grpcMethodName, List<String> decisionIds,
                         boolean policy, String title, String rowActionForAggregateId, String projectId,
                         String description) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion,
                mcpDescription, restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue,
                asyncOrderingKey, asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds,
                timeoutMs, transactionBoundary, idempotencyEnabled, idempotencyKeyField,
                rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                decisionIds, policy, title, rowActionForAggregateId, projectId, description,
                null, null, null);
    }

    /** Backward-compatible constructor (pre-title/rowAction callers). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc,
                         boolean exposedAsMcp, boolean exposedAsAsync, boolean exposedAsUi,
                         String inputModelId, String outputModelId, List<UseCaseStepEntity> steps,
                         List<String> allowedRoles, List<String> allowedScopes, String apiVersion,
                         String mcpDescription, String restHttpMethod, String restPath,
                         Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
                         String asyncTopicName, String asyncConsumerGroup, boolean cacheable,
                         Integer cacheTtlSeconds, Long timeoutMs, String transactionBoundary,
                         boolean idempotencyEnabled, String idempotencyKeyField,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond,
                         String grpcServiceName, String grpcMethodName, List<String> decisionIds,
                         boolean policy, String projectId) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion,
                mcpDescription, restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue,
                asyncOrderingKey, asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds,
                timeoutMs, transactionBoundary, idempotencyEnabled, idempotencyKeyField,
                rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                decisionIds, policy, null, null, projectId, null);
    }

    /** Backward-compatible constructor (pre-policy callers). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc,
                         boolean exposedAsMcp, boolean exposedAsAsync, boolean exposedAsUi,
                         String inputModelId, String outputModelId, List<UseCaseStepEntity> steps,
                         List<String> allowedRoles, List<String> allowedScopes, String apiVersion,
                         String mcpDescription, String restHttpMethod, String restPath,
                         Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
                         String asyncTopicName, String asyncConsumerGroup, boolean cacheable,
                         Integer cacheTtlSeconds, Long timeoutMs, String transactionBoundary,
                         boolean idempotencyEnabled, String idempotencyKeyField,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond,
                         String grpcServiceName, String grpcMethodName, List<String> decisionIds) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion,
                mcpDescription, restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue,
                asyncOrderingKey, asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds,
                timeoutMs, transactionBoundary, idempotencyEnabled, idempotencyKeyField,
                rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                decisionIds, false, null, null, null, null);
    }

    /** Backward-compatible constructor (pre-decisionIds callers). */
    public UseCaseEntity(String id, String name, boolean exposedAsRest, boolean exposedAsGrpc,
                         boolean exposedAsMcp, boolean exposedAsAsync, boolean exposedAsUi,
                         String inputModelId, String outputModelId, List<UseCaseStepEntity> steps,
                         List<String> allowedRoles, List<String> allowedScopes, String apiVersion,
                         String mcpDescription, String restHttpMethod, String restPath,
                         Integer asyncRetryCount, String asyncDeadLetterQueue, String asyncOrderingKey,
                         String asyncTopicName, String asyncConsumerGroup, boolean cacheable,
                         Integer cacheTtlSeconds, Long timeoutMs, String transactionBoundary,
                         boolean idempotencyEnabled, String idempotencyKeyField,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond,
                         String grpcServiceName, String grpcMethodName) {
        this(id, name, exposedAsRest, exposedAsGrpc, exposedAsMcp, exposedAsAsync, exposedAsUi,
                inputModelId, outputModelId, steps, allowedRoles, allowedScopes, apiVersion,
                mcpDescription, restHttpMethod, restPath, asyncRetryCount, asyncDeadLetterQueue,
                asyncOrderingKey, asyncTopicName, asyncConsumerGroup, cacheable, cacheTtlSeconds,
                timeoutMs, transactionBoundary, idempotencyEnabled, idempotencyKeyField,
                rateLimitEnabled, rateLimitRequestsPerSecond, grpcServiceName, grpcMethodName,
                List.of(), false, null, null, null, null);
    }
}
