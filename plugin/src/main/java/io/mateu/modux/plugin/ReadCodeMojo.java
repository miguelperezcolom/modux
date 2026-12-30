package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Reads the compiled code of a system that already exists and writes what it says of itself: its modules,
 * which tables each one touches, and what holds them together. The code is not run, and nothing of it changes.
 */
@Mojo(name = "read-code", threadSafe = true)
public class ReadCodeMojo extends AbstractMojo {

    /** The name of the system, the same its tables were imported with. */
    @Parameter(property = "modux.system", required = true)
    private String system;

    /** Its compiled code: a .jar, a .war, an .ear, or a folder with them or with classes. */
    @Parameter(property = "modux.code", required = true)
    private String code;

    /** The package of the system. By default, the one its classes share, without the libraries it carries. */
    @Parameter(property = "modux.package")
    private String basePackage;

    /** How many packages below that one make a module. */
    @Parameter(property = "modux.depth", defaultValue = "1")
    private int depth = 1;

    /** The folder of the document. */
    @Parameter(property = "modux.legacy.output", defaultValue = "${project.basedir}/docs/legacy")
    private String output;

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    @Override
    public void execute() throws MojoExecutionException {
        var from = Path.of(code);
        if (!Files.exists(from)) throw new MojoExecutionException("There is nothing at " + from.toAbsolutePath());
        try {
            var tables = tables();
            var read = LegacyCode.read(from, basePackage, depth, tables);
            if (read.classes.isEmpty()) throw new MojoExecutionException(nothing(read));
            if (!read.checked) getLog().warn("Nobody has said which tables exist: import them with modux:import-database -Dmodux.system=\"" + system + "\" so that the names can be checked");
            getLog().info("Modux read-code: " + read.classes.values().stream().mapToInt(java.util.Set::size).sum() + " classes of " + (read.base.isEmpty() ? "every package" : read.base.replace('/', '.')) + " in " + read.classes.size() + " modules, " + read.tables.size() + " tables");
            new LegacyDocument(system, read).write(Path.of(output)).forEach(file -> getLog().info("Modux: written to " + file));
        } catch (MojoExecutionException e) {
            throw e;
        } catch (Exception e) {
            throw new MojoExecutionException("The code could not be read: " + e.getMessage(), e);
        }
    }

    private String nothing(LegacyCode read) {
        var others = read.otherPackages.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(8)
                .map(e -> e.getKey() + " (" + e.getValue() + ")").collect(Collectors.joining(", "));
        return "No classes " + (basePackage == null ? "of its own in " + code + ": say its package with -Dmodux.package" : "of the package " + basePackage + " in " + code)
                + (others.isEmpty() ? "" : ". There are of " + others);
    }

    /** The tables imported from the database of the system, if there is a model and they were. */
    private List<String> tables() throws Exception {
        var model = ModuxModel.locate(modelPath);
        if (!Files.exists(model)) return List.of();
        return ModuxModel.readAll(model).listOf("externalSystems").stream().map(ExternalSystemEntity.class::cast)
                .filter(s -> system.equalsIgnoreCase(s.name()) || system.equals(s.id())).filter(s -> s.tables() != null)
                .flatMap(s -> s.tables().stream()).map(ExternalSystemTableEntity::name).filter(java.util.Objects::nonNull).toList();
    }
}
