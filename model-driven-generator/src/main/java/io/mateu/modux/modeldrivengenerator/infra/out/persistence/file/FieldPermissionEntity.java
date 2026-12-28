package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** A field of an aggregate and the permission that seeing it asks for, on top of the one that reads the row. */
public record FieldPermissionEntity(
        String fieldId,
        String permissionId
) {
}
