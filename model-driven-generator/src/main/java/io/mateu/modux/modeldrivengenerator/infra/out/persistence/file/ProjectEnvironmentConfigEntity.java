package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

@lombok.Builder(toBuilder = true)
public record ProjectEnvironmentConfigEntity(
        String environment,
        String kubernetesClusterUrl,
        String kubernetesNamespace,
        String kubernetesContext,
        String kubernetesToken,
        String kubernetesCertificateAuthorityData,
        String terraformBackendBucket,
        String terraformBackendRegion,
        String terraformBackendKey,
        String terraformWorkspace,
        String iamServerUrl,
        String iamRealm,
        String iamClientId,
        String iamClientSecret,
        String iamAudience,
        String messageBrokerUrl,
        String messageBrokerUsername,
        String messageBrokerPassword,
        String tracingEndpoint,
        String metricsEndpoint,
        String loggingEndpoint,
        String llmApiUrl,
        String llmApiKey,
        String llmModel,
        String cacheUrl,
        String cacheUsername,
        String cachePassword,
        String fileStorageBucket,
        String fileStorageRegion,
        String fileStorageAccessKey,
        String fileStorageSecretKey,
        String fileStorageEndpoint,
        String emailHost,
        Integer emailPort,
        String emailUsername,
        String emailPassword,
        String emailFrom,
        String secretsEndpoint,
        String secretsToken,
        String ingressDomain,
        Boolean ingressTlsEnabled,
        String ingressClassName,
        /** Where this environment runs: KUBERNETES (kubernetesContext) or DOCKER (the local compose). */
        String deployTarget,
        /** Images go here (docker.io/<user>, ghcr.io/<user>); falls back to the deployment's dockerRegistry. */
        String imageRegistry,
        /** Who serves the DNS of its URLs: NETLIFY, CLOUDFLARE, HETZNER, GODADDY (token from the environment, never here). */
        String dnsProvider,
        /** cert-manager ClusterIssuer for the ingress certificates (e.g. letsencrypt). */
        String certIssuer,
        /** What stands behind each content store here (see {@link ContentStoreEntity}). */
        java.util.List<ContentStoreBindingEntity> contentStores,
        /**
         * The schema registry of the AVRO events, when the environment has one: its
         * Confluent-compatible API. None: one is installed next to the system. Its user and
         * password, if any, are in the environment's secrets.
         */
        String schemaRegistryUrl,
        /** The copies of its data: its databases and the files it keeps. None: it has no copies. */
        BackupEntity backup
) {}
