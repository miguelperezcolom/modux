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
        String deletePermissionId,
        /** The fields only some of those who see the row may see: a margin, a salary. Anyone else gets them empty. */
        java.util.List<FieldPermissionEntity> fieldPermissions
) {

    public CrudPermissionsEntity(String viewPermissionId, String createPermissionId, String updatePermissionId, String deletePermissionId) {
        this(viewPermissionId, createPermissionId, updatePermissionId, deletePermissionId, null);
    }
}
