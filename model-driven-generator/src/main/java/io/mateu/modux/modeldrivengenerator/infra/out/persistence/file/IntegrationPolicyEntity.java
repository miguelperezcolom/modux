package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** Optional operational metadata for an outbound gateway. Contains no connection settings. */
public record IntegrationPolicyEntity(
        String integrationId,
        String source,
        String target,
        String version,
        Integer sloMs,
        String owner,
        String runbook
) {}
