package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * What each thing the generated screens and API do with an aggregate's rows asks for, with locally
 * managed permissions. A create, update or delete use case that names its own permission goes by that one.
 */
@lombok.Builder(toBuilder = true)
public record CrudPermissionsEntity(
        String viewPermissionId,
        String createPermissionId,
        String updatePermissionId,
        String deletePermissionId
) {
}
