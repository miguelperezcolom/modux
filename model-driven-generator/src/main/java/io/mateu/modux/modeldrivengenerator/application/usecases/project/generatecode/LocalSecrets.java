package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashSet;

/**
 * The secrets a generated system needs to run on this machine (the login's signing key, the
 * scaffold users' passwords, the system identity's…): random, written once into the output's
 * {@code .env} — which the generated .gitignore keeps out of git, and which docker compose and
 * up.sh read. A value already there is never changed; only the missing ones are added.
 */
public final class LocalSecrets {

    private static final SecureRandom RANDOM = new SecureRandom();

    private LocalSecrets() {
    }

    /** Adds to {@code <output>/.env} every one of {@code names} it does not define yet. */
    public static void ensure(Path output, Collection<String> names) {
        try {
            var file = output.resolve(".env");
            var lines = Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : new ArrayList<String>();
            var defined = new LinkedHashSet<String>();
            for (var line : lines) {
                var eq = line.indexOf('=');
                if (eq > 0 && !line.stripLeading().startsWith("#")) defined.add(line.substring(0, eq).trim());
            }
            var missing = names.stream().filter(n -> !defined.contains(n)).distinct().toList();
            if (missing.isEmpty()) return;
            var out = new ArrayList<>(lines);
            if (out.stream().noneMatch(l -> l.startsWith("# Secrets of this machine"))) {
                out.add("# Secrets of this machine's stack, generated at random by modux (git-ignored; never commit them).");
            }
            for (var name : missing) out.add(name + "=" + random());
            Files.createDirectories(output);
            Files.write(file, out, StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException notPosix) {
                // Windows: the folder's own permissions apply
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String random() {
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
