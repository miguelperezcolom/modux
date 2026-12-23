package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelJsonSchemaGenerator;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Starts a modux project in an empty directory, with no pom yet: what an archetype would do, in
 * one command.
 *
 * <pre>
 * mvn io.mateu.modux:modux-maven-plugin:init -Dmodux.name="Biblioteca" -Dmodux.package=com.acme.biblioteca
 * </pre>
 *
 * <p>Writes a {@code pom.xml} that carries only the plugin (the code is generated into
 * {@code generated/}), the model directory {@code modux/} with its project element and the JSON
 * schema (completion and validation in any editor), and a {@code .gitignore} that keeps the
 * generated system out of git (its {@code *-custom} modules in). Nothing that exists is overwritten.
 */
@Mojo(name = "init", requiresProject = false, threadSafe = true)
public class InitMojo extends AbstractMojo {

    /** The project's name, as people read it. */
    @Parameter(property = "modux.name", defaultValue = "My project")
    private String name;

    /** The Java package of the generated code. */
    @Parameter(property = "modux.package", defaultValue = "com.example.app")
    private String packageName;

    /** The language of the generated UI and messages (es, en…). */
    @Parameter(property = "modux.locale", defaultValue = "en")
    private String locale;

    /** Where to start it: the current directory. */
    @Parameter(property = "modux.dir", defaultValue = "${user.dir}")
    private String dir;

    /**
     * The generated system stays out of git, but not its custom zone: generated/{service}/{service}-custom
     * is hand-written code (two-zone codegen). Git cannot re-include a file under an ignored directory,
     * so each level is ignored by its contents and the custom modules are let back in.
     */
    static final String GITIGNORE = "# the generated system: regenerate it with mvn modux:generate\n"
            + "# (but not the *-custom modules: they hold your code — commit them)\n"
            + "generated/*\n"
            + "!generated/*/\n"
            + "generated/*/*\n"
            + "!generated/*/*-custom/\n"
            + "target/\n";

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var root = Path.of(dir);
            var id = slug(name);
            var version = pluginVersion();
            write(root.resolve("pom.xml"), String.format("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<project xmlns=\"http://maven.apache.org/POM/4.0.0\"\n"
                    + "         xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n"
                    + "         xsi:schemaLocation=\"http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd\">\n"
                    + "    <modelVersion>4.0.0</modelVersion>\n"
                    + "    <!-- Only the model (modux/) and the plugin: the code is generated into generated/ -->\n"
                    + "    <groupId>%s</groupId>\n"
                    + "    <artifactId>%s</artifactId>\n"
                    + "    <version>0.1.0</version>\n"
                    + "    <packaging>pom</packaging>\n"
                    + "    <build>\n"
                    + "        <plugins>\n"
                    + "            <plugin>\n"
                    + "                <groupId>io.mateu.modux</groupId>\n"
                    + "                <artifactId>modux-maven-plugin</artifactId>\n"
                    + "                <version>%s</version>\n"
                    + "            </plugin>\n"
                    + "        </plugins>\n"
                    + "    </build>\n"
                    + "</project>\n", packageName, id, version));
            write(root.resolve(ModuxModel.DEFAULT_PATH).resolve("projects").resolve(id + ".yaml"), String.format("id: %s\n"
                    + "name: %s\n"
                    + "outputPath: generated\n"
                    + "packageName: %s\n"
                    + "defaultLocale: %s\n"
                    + "serviceIds: []\n", id, yamlString(name), packageName, locale));
            write(root.resolve(ModuxModel.DEFAULT_PATH).resolve(SchemaMojo.SCHEMA_FILE),
                    new com.fasterxml.jackson.databind.ObjectMapper().writerWithDefaultPrettyPrinter()
                            .writeValueAsString(new ModelJsonSchemaGenerator().fullSchema()));
            write(root.resolve(".gitignore"), GITIGNORE);
            // something to open: the graphical editor works on a view
            write(root.resolve("views").resolve("main.modux-view.yaml"), String.format("viewId: main\nname: %s\nmemberIds: []\n", yamlString(name)));
            getLog().info("Modux: project '" + name + "' started in " + root.toAbsolutePath()
                    + ". Draw it: open views/main.modux-view.yaml in IntelliJ with the Modux plugin, or write it in modux/ (mvn modux:validate). Then mvn modux:generate.");
        } catch (Exception e) {
            throw new MojoExecutionException("Could not start the project: " + e.getMessage(), e);
        }
    }

    private void write(Path file, String content) throws Exception {
        if (Files.exists(file)) {
            getLog().info("Modux: " + file + " exists, left as it is");
            return;
        }
        Files.createDirectories(file.getParent() == null ? Path.of(".") : file.getParent());
        Files.writeString(file, content);
    }

    /** The version of this plugin, so the new pom asks for the one that wrote it. */
    private static String pluginVersion() {
        var version = InitMojo.class.getPackage().getImplementationVersion();
        if (version != null) return version;
        try (var in = InitMojo.class.getResourceAsStream("/META-INF/maven/io.mateu.modux/modux-maven-plugin/pom.properties")) {
            if (in != null) {
                var props = new java.util.Properties();
                props.load(in);
                return props.getProperty("version", "LATEST");
            }
        } catch (Exception ignored) {
            // fall through
        }
        return "LATEST";
    }

    static String slug(String value) {
        var slug = value == null ? "" : java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        return slug.isEmpty() ? "project" : slug;
    }

    private static String yamlString(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
