package io.mateu.modux.modeldrivengenerator.application.usecases.project.importdatabase;

/**
 * @param system   the name of the system the database belongs to
 * @param url      its JDBC URL; neither it nor the credentials are written to the model
 * @param schema   the schema to read; null reads the connection's own
 * @param tables   a regular expression the names of the tables to read match whole; null reads all
 */
public record ImportDatabaseCommand(String system, String url, String user, String password, String schema, String tables) {

    /** Without the password. */
    @Override
    public String toString() {
        return "ImportDatabaseCommand[system=" + system + ", schema=" + schema + ", tables=" + tables + "]";
    }
}
