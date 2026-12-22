package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The tests of the custom zone that scenarios became. They belong to the developer, who may rename
 * or move them: each is found by the line that says which scenario it is, not by its file name.
 */
final class ScenarioTests {

    static final String MARK = "modux-scenario:";

    private ScenarioTests() {}

    /** The test already written for a scenario, wherever the developer has it. */
    static Optional<Path> find(Path testRoot, String key) {
        if (!Files.isDirectory(testRoot)) return Optional.empty();
        var mark = Pattern.compile(Pattern.quote(MARK + key) + "\\s*$", Pattern.MULTILINE);
        try (var files = Files.walk(testRoot)) {
            return files.filter(f -> f.toString().endsWith(".java")).sorted()
                    .filter(f -> mark.matcher(read(f)).find()).findFirst();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Whether the test still quotes what the scenario says today. */
    static boolean quotes(Path test, String text) {
        return flat(read(test).replaceAll("(?m)^\\s*\\*", " ")).contains(flat(String.join("\n", lines(text))));
    }

    /** The text as lines of a comment: nothing in it can end the comment. */
    static List<String> lines(String text) {
        return text.strip().lines().map(String::strip).filter(l -> !l.isEmpty())
                // a backslash-u in a comment is still read by the compiler
                .map(l -> l.replace("*/", "* /").replace("\\u", "\\ u")).toList();
    }

    private static String flat(String s) {
        return s.replaceAll("\\s+", " ").strip();
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
