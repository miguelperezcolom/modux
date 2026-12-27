package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** Who decides what a signed-in person may do. */
public enum AuthorizationMode {
    /** The identity provider's roles, as they come in its token. The default. */
    PROVIDER_ROLES,
    /** The Access service: the identity provider only says who the person is. */
    LOCAL_PERMISSIONS
}
