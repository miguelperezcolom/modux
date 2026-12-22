package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * A table (or equivalent dataset) owned by an external/legacy system. Declaring it lets a
 * projection read it into a read model — the classic legacy-integration move — with the
 * partner modelled instead of hidden behind a pipe.
 */
public record ExternalSystemTableEntity(
        String id,
        /** As its database knows it, with its schema when it matters ({@code ventas.pedidos}). */
        String name,
        String description,
        /**
         * The database whose log its changes are captured from (CDC, with Debezium): every insert,
         * update and delete reaches the projections that read the table as it happens. Without it,
         * they read the whole table every minute.
         */
        ChangeCapture changeCapture,
        /** What a row of it is: its columns, as the fields of a model. With it, it is translated like any other model. */
        String modelId
) {
    public enum ChangeCapture { POSTGRES, MYSQL, MARIADB, SQLSERVER, ORACLE }

    /** Backward-compatible constructor (pre-CDC callers and stores). */
    public ExternalSystemTableEntity(String id, String name, String description) {
        this(id, name, description, null, null);
    }

    /** Backward-compatible constructor (pre-modelId callers and stores). */
    public ExternalSystemTableEntity(String id, String name, String description, ChangeCapture changeCapture) {
        this(id, name, description, changeCapture, null);
    }
}
