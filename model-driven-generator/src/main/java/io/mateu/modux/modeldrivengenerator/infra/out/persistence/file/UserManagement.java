package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** Whether the system may write in an identity provider. */
public enum UserManagement {
    /** Ours: the Access service creates and disables its users. */
    MANAGED,
    /** Somebody else's (a customer's directory): it is read, never written. */
    READ_ONLY
}
