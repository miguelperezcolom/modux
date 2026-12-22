package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.FileStorageProvider;

/**
 * What stands behind a content store in one environment. The credentials are never here: they come
 * from the environment's secrets.
 */
public record ContentStoreBindingEntity(
        String contentStoreId,
        /** S3 covers every S3-compatible provider (AWS, Hetzner, Cloudflare R2, SeaweedFS…). */
        FileStorageProvider provider,
        /** PROVIDED: the provider's, only configured. DEPLOYED: installed next to the system. */
        ContentStoreMode mode,
        String bucket,
        String region,
        /** Where the services reach it; null = AWS's own for the region. */
        String endpoint,
        /** Where browsers reach it, when they do: files are then served straight from it, not through the service. */
        String publicEndpoint
) {
}
