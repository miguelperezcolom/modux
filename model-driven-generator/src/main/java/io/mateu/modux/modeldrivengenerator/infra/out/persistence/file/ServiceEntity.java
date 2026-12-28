package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.DbMigrationTool;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import lombok.Builder;

import java.util.List;

@Builder(toBuilder = true)
public record ServiceEntity(
        String id,
        String name,
        String gitRepository,
        String dockerImageRegistry,
        String dockerImageName,
        Integer port,
        String contextPath,
        String database,
        DbMigrationTool dbMigrationTool,
        Integer kubernetesReplicas,
        String kubernetesCpuRequest,
        String kubernetesCpuLimit,
        String kubernetesMemoryRequest,
        String kubernetesMemoryLimit,
        boolean kubernetesHpaEnabled,
        Integer kubernetesHpaMinReplicas,
        Integer kubernetesHpaMaxReplicas,
        Integer kubernetesHpaCpuThreshold,
        String livenessProbe,
        String readinessProbe,
        String startupProbe,
        boolean openApiDocumentationEnabled,
        boolean circuitBreakerEnabled,
        Integer circuitBreakerThreshold,
        Long connectionTimeoutMs,
        Long readTimeoutMs,
        Long writeTimeoutMs,
        String deploymentStrategy,
        String owner,
        List<String> gatewayIds,
        List<EnvVarEntity> envVars,
        /** Language and framework for this service and every module it deploys. Absent means java-spring-boot. */
        String targetProfile,
        String javaVersion,
        boolean outboxEnabled,
        boolean outboxEncryptionEnabled,
        boolean kafkaEncryptionEnabled,
        String outboxTableName,
        /** The modules this service deploys — the ONLY link between topology and content. */
        List<String> moduleIds,
        /** The URLs this service answers at (one or more). */
        List<String> urlIds
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** Free-text description — shown on hover in the editor, edited in the ficha. */
        String description,
        /**
         * Where the pacts of those who call this service are, for its tests to verify it keeps them: a
         * folder next to the model ({@code pacts}) or the address of a Pact Broker. Each pact names this
         * service as its provider.
         */
        String consumerPactsFrom,
        /** FUTURE: planned, not there yet, nothing is generated for it. DEPRECATED: on its way out, generated and marked. */
        ElementState state
) implements Identifiable {

    public ServiceEntity {
        if (gatewayIds == null) gatewayIds = List.of();
        if (envVars == null) envVars = List.of();
        if (moduleIds == null) moduleIds = List.of();
        if (urlIds == null) urlIds = List.of();
    }
}
