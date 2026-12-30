package io.mateu.modux.plugin;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Finishes what Git could not merge in the model.
 *
 * <p>Git merges lines, so two people who each add something to the same list are in conflict. After a merge, a rebase
 * or a cherry-pick that stopped, this takes the three versions Git keeps of each file of the model and of each view,
 * merges them by what they say and stages the result. What both sides changed is left to a person. It never commits.
 */
@Mojo(name = "merge", requiresProject = false, threadSafe = true)
public class MergeMojo extends AbstractMojo {

    static final String VIEW_SUFFIX = ".modux-view.yaml";

    @Parameter(property = "modux.modelPath", defaultValue = "${project.basedir}/" + ModuxModel.DEFAULT_PATH)
    private String modelPath;

    /** Which side stays where both changed the same thing: `mine` or `theirs`. Unless said, those files are left in conflict. */
    @Parameter(property = "modux.keep")
    private String keep;

    private static final YAMLMapper YAML = YAMLMapper.builder()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER, YAMLGenerator.Feature.SPLIT_LINES)
            .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES, YAMLGenerator.Feature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS,
                    YAMLGenerator.Feature.INDENT_ARRAYS_WITH_INDICATOR)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    static MergeMojo of(Path model, String keep) {
        var mojo = new MergeMojo();
        mojo.modelPath = model.toString();
        mojo.keep = keep;
        return mojo;
    }

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        var chosen = chosen();
        try {
            var model = ModuxModel.locate(modelPath).toAbsolutePath().normalize();
            var folder = Files.isDirectory(model) ? model : model.getParent();
            if (folder == null || !Files.isDirectory(folder)) throw new MojoExecutionException("There is no model in " + model);
            var root = Path.of(text(git(folder, "rev-parse", "--show-toplevel")).strip());
            var conflicts = conflicts(root);
            var ours = root.relativize(root.getFileSystem().getPath(model.toRealPath().toString())).toString().replace(File.separatorChar, '/');
            var merged = 0;
            var left = 0;
            var others = 0;
            var rebasing = rebasing(root);
            for (var conflict : conflicts.entrySet()) {
                var file = conflict.getKey();
                if (!file.endsWith(VIEW_SUFFIX) && !file.equals(ours) && !(inside(file, ours) && file.endsWith(".yaml"))) {
                    others++;
                    continue;
                }
                if (merge(root, file, conflict.getValue(), rebasing, chosen)) merged++;
                else left++;
            }
            if (merged + left == 0) getLog().info("Modux: no file of the model is in conflict.");
            if (merged > 0) getLog().info("Modux: " + merged + " file(s) merged and staged.");
            if (others > 0) getLog().warn("Modux: " + others + " file(s) in conflict are not of the model: they are yours to resolve.");
            if (left > 0)
                throw new MojoFailureException(left + " file(s) need you: resolve them by hand, or say -Dmodux.keep=mine or -Dmodux.keep=theirs");
            check(model);
        } catch (IOException e) {
            throw new MojoExecutionException("Could not merge the model: " + e.getMessage(), e);
        }
    }

    private ModelMerge.Side chosen() throws MojoExecutionException {
        if (keep == null || keep.isBlank()) return null;
        try {
            return ModelMerge.Side.valueOf(keep.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException("modux.keep is mine or theirs, not '" + keep + "'");
        }
    }

    /** Each side may be right and the two together wrong: one removes what the other starts to use. */
    private void check(Path model) throws MojoFailureException {
        List<String> dangling;
        try {
            dangling = ValidateMojo.dangling(model);
        } catch (Exception e) {
            throw new MojoFailureException("The model cannot be read: " + e.getMessage(), e);
        }
        dangling.forEach(problem -> getLog().error("Modux: " + problem));
        if (!dangling.isEmpty()) throw new MojoFailureException(dangling.size() + " dangling reference(s) in the merged model");
    }

    /** Merges one file and stages it, or says why not and leaves it as Git did. */
    private boolean merge(Path root, String file, String[] versions, boolean rebasing, ModelMerge.Side chosen) throws IOException {
        // in a rebase Git's «ours» is the branch underneath, and what is being moved is mine
        String mineId = versions[rebasing ? 3 : 2], theirsId = versions[rebasing ? 2 : 3];
        var texts = new String[]{blob(root, versions[1]), blob(root, mineId), blob(root, theirsId)};
        var values = new Object[3];
        try {
            for (int i = 0; i < 3; i++) values[i] = texts[i] == null || texts[i].isBlank() ? null : YAML.readValue(texts[i], Map.class);
        } catch (JsonProcessingException e) {
            getLog().warn("Modux: " + file + " is not YAML that can be read: " + e.getOriginalMessage());
            return false;
        }
        var merge = new ModelMerge(chosen == null ? ModelMerge.Side.MINE : chosen);
        var result = merge.merge(values[0], values[1], values[2]);
        if (chosen == null && !merge.clashes().isEmpty()) {
            var name = ModelMerge.nameOf(values[1] != null ? values[1] : values[2], "");
            for (var clash : merge.clashes()) getLog().warn("Modux: " + say(file, name, clash));
            return false;
        }
        var target = root.resolve(file);
        if (result == null) {
            git(root, "rm", "-q", "-f", "--", file);
            return true;
        }
        var yaml = YAML.writeValueAsString(result);
        if (!ModelMerge.same(result, YAML.readValue(yaml, Map.class)))
            throw new IOException(file + " would not say the same once written; it is left as it was");
        Files.createDirectories(target.getParent());
        Files.writeString(target, yaml);
        git(root, "add", "--", file);
        if (Arrays.stream(texts).anyMatch(text -> text != null && text.lines().anyMatch(line -> line.stripLeading().startsWith("#"))))
            getLog().warn("Modux: " + file + " had comments, and they are not in the merged file.");
        return true;
    }

    private static String say(String file, String name, ModelMerge.Clash clash) {
        var where = new ArrayList<>(clash.path());
        if (!name.isEmpty()) where.addFirst(name);
        return file + ": " + String.join(" › ", where) + (clash.order() ? " (the order)" : "")
                + ": mine «" + say(clash.mine()) + "», theirs «" + say(clash.theirs()) + "»";
    }

    private static String say(Object value) {
        if (value == null) return "removed";
        if (value instanceof List<?> list && list.stream().noneMatch(item -> item instanceof Map || item instanceof List))
            return String.join(", ", list.stream().map(String::valueOf).toList());
        return value instanceof Map || value instanceof List ? "changed" : String.valueOf(value);
    }

    private static boolean inside(String file, String folder) {
        return folder.isEmpty() || file.startsWith(folder + "/");
    }

    private static boolean rebasing(Path root) throws IOException {
        for (var state : List.of("rebase-merge", "rebase-apply"))
            if (Files.exists(root.resolve(text(git(root, "rev-parse", "--git-path", state)).strip()))) return true;
        return false;
    }

    /** The files Git left unmerged, with the blobs of the common version (1), ours (2) and theirs (3). */
    private static Map<String, String[]> conflicts(Path root) throws IOException {
        var files = new TreeMap<String, String[]>();
        for (var entry : text(git(root, "ls-files", "-u", "-z")).split("\0")) {
            if (entry.isEmpty()) continue;
            var tab = entry.indexOf('\t');
            var fields = entry.substring(0, tab).split(" ");
            files.computeIfAbsent(entry.substring(tab + 1), f -> new String[4])[Integer.parseInt(fields[2])] = fields[1];
        }
        return files;
    }

    private static String blob(Path root, String id) throws IOException {
        return id == null ? null : text(git(root, "cat-file", "blob", id));
    }

    private static String text(byte[] output) {
        return new String(output, StandardCharsets.UTF_8);
    }

    private static byte[] git(Path folder, String... arguments) throws IOException {
        var command = new ArrayList<>(List.of("git", "-C", folder.toString()));
        command.addAll(List.of(arguments));
        var errors = Files.createTempFile("modux-git", ".txt");
        try {
            var process = new ProcessBuilder(command).redirectError(errors.toFile()).start();
            process.getOutputStream().close();
            var output = process.getInputStream().readAllBytes();
            if (process.waitFor() != 0) throw new IOException("git " + arguments[0] + ": " + Files.readString(errors).strip());
            return output;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("git " + arguments[0] + " was interrupted", e);
        } finally {
            Files.deleteIfExists(errors);
        }
    }
}
