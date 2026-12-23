package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.importdatabase.ImportDatabaseCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.importdatabase.ImportDatabaseUseCase;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Reads the tables of a database that already exists into the model: an external system with its
 * tables, and a model for what a row of each one is. It reads the structure, never the data.
 */
@Mojo(name = "import-database")
public class ImportDatabaseMojo extends AbstractMojo {

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    /** The name of the system the database belongs to. */
    @Parameter(property = "modux.system", required = true)
    private String system;

    /** The JDBC URL of the database. It is not written to the model. */
    @Parameter(property = "modux.dbUrl", required = true)
    private String dbUrl;

    @Parameter(property = "modux.dbUser")
    private String dbUser;

    /** The environment variable that holds the password, so that it is not in the command line. */
    @Parameter(property = "modux.dbPasswordVariable", defaultValue = "MODUX_DB_PASSWORD")
    private String dbPasswordVariable = "MODUX_DB_PASSWORD";

    /** The schema to read (the database, in MySQL and MariaDB). By default, the connection's own. */
    @Parameter(property = "modux.dbSchema")
    private String dbSchema;

    /** A regular expression: only the tables whose whole name matches it. By default, all. */
    @Parameter(property = "modux.dbTables")
    private String dbTables;

    @Override
    public void execute() throws MojoExecutionException {
        var model = ModuxModel.modelFile(modelPath, null);
        getLog().info("Modux import-database: " + system + " into " + model);
        System.setProperty("modux.model-file", model.toString());
        try (var ctx = ModuxContext.create()) {
            ctx.getBean(ImportDatabaseUseCase.class)
               .handle(new ImportDatabaseCommand(system, dbUrl, dbUser, System.getenv(dbPasswordVariable), dbSchema, dbTables));
        } catch (Exception e) {
            throw new MojoExecutionException("Database import failed: " + e.getMessage(), e);
        }
    }
}
