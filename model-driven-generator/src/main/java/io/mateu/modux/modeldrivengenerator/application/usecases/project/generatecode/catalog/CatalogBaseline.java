package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * The catalogue the change log compares with — the last published one: {@code
 * docs/catalog.baseline.json} in the generated system when it exists (copy {@code catalog.json}
 * there when publishing a version), else the {@code docs/catalog.json} of the latest git tag of
 * the repository the system lives in. Without either there is no change log.
 */
public final class CatalogBaseline {

    /** The baseline file, relative to the generated system. */
    public static final String FILE = "docs/catalog.baseline.json";

    /** What it is (the release it says it is, else {@link #FILE} or {@code git tag <name>}) and the catalogue. */
    public record Baseline(String label, JsonNode catalog) {}

    private CatalogBaseline() {
    }

    public static Optional<Baseline> find(Path system) {
        var mapper = new ObjectMapper();
        try {
            var file = system.resolve(FILE);
            if (Files.isRegularFile(file)) {
                var catalog = mapper.readTree(file.toFile());
                return Optional.of(new Baseline(catalog.path("release").asText(FILE), catalog));
            }
            if (!Files.isDirectory(system)) return Optional.empty();
            var tag = git(system, "describe", "--tags", "--abbrev=0");
            if (tag == null || tag.isBlank()) return Optional.empty();
            var prefix = git(system, "rev-parse", "--show-prefix");
            var json = git(system, "show", tag.strip() + ":" + (prefix == null ? "" : prefix.strip()) + "docs/catalog.json");
            if (json == null || json.isBlank()) return Optional.empty();
            return Optional.of(new Baseline("git tag " + tag.strip(), mapper.readTree(json)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** A git command's output in {@code dir}, or null when it fails (not a repository, no tag, no file). */
    private static String git(Path dir, String... args) throws Exception {
        var command = new ArrayList<String>(List.of("git", "-C", dir.toString()));
        command.addAll(List.of(args));
        var process = new ProcessBuilder(command).redirectErrorStream(false).start();
        process.getOutputStream().close();
        var out = process.getInputStream().readAllBytes();
        process.getErrorStream().readAllBytes();
        if (!process.waitFor(10, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            return null;
        }
        return process.exitValue() == 0 ? new String(out, StandardCharsets.UTF_8) : null;
    }
}
