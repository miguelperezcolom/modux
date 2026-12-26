package io.mateu.modux.modeldrivengenerator.e2e;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The example models under {@code sample/}, copied before a test loads them: loading a store
 * writes its JSON schema next to it ({@code model-driven-store-schema.json}), and the samples must
 * stay as they are in the repository.
 */
final class SampleModels {

    private SampleModels() {
    }

    /**
     * A copy of {@code sample} (a single-file store, {@code model-driven-store.yaml}, or a granular
     * {@code .modux} directory) under {@code tmp}; returns the path to load.
     */
    static Path copyOf(Path sample, Path tmp) {
        var source = sample.toAbsolutePath().normalize();
        try {
            var target = Files.createTempDirectory(tmp, "sample-").resolve(source.getFileName().toString());
            if (!Files.isDirectory(source)) {
                Files.copy(source, target);
                return target;
            }
            try (var files = Files.walk(source)) {
                for (var f : (Iterable<Path>) files::iterator) {
                    var to = target.resolve(source.relativize(f).toString());
                    if (Files.isDirectory(f)) Files.createDirectories(to);
                    else Files.copy(f, to);
                }
            }
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
