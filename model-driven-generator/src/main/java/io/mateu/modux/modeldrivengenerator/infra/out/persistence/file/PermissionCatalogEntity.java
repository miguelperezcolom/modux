package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/** The permissions a bounded context owns, with locally managed permissions ({@link AuthorizationEntity}). */
@lombok.Builder(toBuilder = true)
public record PermissionCatalogEntity(
        /**
         * What the context is called in the tokens ({@code sales}): it does not change when the bounded
         * context is renamed. The context's name in lower case, when none is given.
         */
        String context,
        List<PermissionEntity> permissions
) {
    public PermissionCatalogEntity {
        if (permissions == null) permissions = List.of();
    }
}
