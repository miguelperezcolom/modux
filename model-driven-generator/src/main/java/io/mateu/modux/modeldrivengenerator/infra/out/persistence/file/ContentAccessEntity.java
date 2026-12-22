package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/**
 * Who sees a content: matching any one of these is enough. It is the rule of a whole content type;
 * one given file may have its own list instead, set while the application runs.
 */
public record ContentAccessEntity(
        /** Roles of the model. */
        List<String> roleIds,
        /** User groups, as the identity provider names them ({@code groups} claim). */
        List<String> groups,
        /** Permissions, as the identity provider names them ({@code permissions} claim). */
        List<String> permissions,
        /** Values of the project's scope (a branch, a company): whoever is granted one of them. */
        List<String> scopes
) {

    public List<String> roleIds() {
        return roleIds != null ? roleIds : List.of();
    }

    public List<String> groups() {
        return groups != null ? groups : List.of();
    }

    public List<String> permissions() {
        return permissions != null ? permissions : List.of();
    }

    public List<String> scopes() {
        return scopes != null ? scopes : List.of();
    }
}
