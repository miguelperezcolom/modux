package io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * Which bit is which permission, for good: {@code permissions.lock}, next to the model and committed
 * with it. It only grows. A new permission takes the next bit; one that leaves the model leaves its bit
 * retired, and no other ever takes it: an old token would grant what nobody granted.
 *
 * <p>Same format as the {@code permissions.json} the applications read ({@code v} and {@code bits},
 * {@code null} for a retired bit), plus who each retired bit was.
 */
public record PermissionLock(Map<String, Context> contexts) {

    public static final String FILE = "permissions.lock";
    private static final ObjectMapper JSON = new ObjectMapper();

    /** @param bits the owner of each bit, {@code null} when retired; @param retired who it was, by bit */
    public record Context(int version, List<String> bits, Map<Integer, String> retired) {
        public Context {
            bits = java.util.Collections.unmodifiableList(new ArrayList<>(bits));
            retired = java.util.Collections.unmodifiableMap(new TreeMap<>(retired));
        }
    }

    public PermissionLock {
        contexts = java.util.Collections.unmodifiableMap(new TreeMap<>(contexts));
    }

    public static PermissionLock empty() {
        return new PermissionLock(Map.of());
    }

    /** The lock of a model, empty when it has none yet. */
    public static PermissionLock read(Path modelDir) {
        var file = modelDir == null ? null : modelDir.resolve(FILE);
        if (file == null || !Files.isRegularFile(file)) return empty();
        try {
            return parse(Files.readString(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @throws IllegalArgumentException when it is not a lock (a merge conflict left in it, say) */
    public static PermissionLock parse(String json) {
        try {
            var contexts = new TreeMap<String, Context>();
            for (var it = JSON.readTree(json).properties().iterator(); it.hasNext(); ) {
                var entry = it.next();
                var bits = new ArrayList<String>();
                var node = entry.getValue();
                if (!node.path("v").isInt() || node.path("v").asInt() < 1 || !node.path("bits").isArray()) {
                    throw new IllegalArgumentException("'" + entry.getKey() + "' needs v and bits");
                }
                for (JsonNode bit : node.path("bits")) bits.add(bit.isNull() ? null : bit.asText());
                var names = bits.stream().filter(java.util.Objects::nonNull).toList();
                if (names.size() != names.stream().distinct().count()) {
                    throw new IllegalArgumentException("'" + entry.getKey() + "' gives two bits to the same permission");
                }
                var retired = new TreeMap<Integer, String>();
                node.path("retired").properties().forEach(r -> retired.put(Integer.valueOf(r.getKey()), r.getValue().asText()));
                contexts.put(entry.getKey(), new Context(node.path("v").asInt(), bits, retired));
            }
            return new PermissionLock(contexts);
        } catch (IOException | NumberFormatException e) {
            throw new IllegalArgumentException("it cannot be read (" + e.getClass().getSimpleName() + ")", e);
        }
    }

    /**
     * The lock once these permissions are the model's: new ones at the end, missing ones retired, and a new
     * version for each context that changed. A context the model no longer has keeps its bits: it may be
     * deployed from somewhere else, and its tokens are still around.
     */
    public PermissionLock with(Map<String, List<String>> permissions) {
        var next = new TreeMap<>(contexts);
        permissions.forEach((name, wanted) -> {
            var old = contexts.get(name);
            var bits = new ArrayList<>(old == null ? List.<String>of() : old.bits());
            var retired = new TreeMap<>(old == null ? Map.<Integer, String>of() : old.retired());
            for (int bit = 0; bit < bits.size(); bit++) {
                if (bits.get(bit) != null && !wanted.contains(bits.get(bit))) {
                    retired.put(bit, bits.get(bit));
                    bits.set(bit, null);
                }
            }
            wanted.stream().filter(p -> !bits.contains(p)).distinct().forEach(bits::add);
            if (old == null) {
                if (!bits.isEmpty()) next.put(name, new Context(1, bits, retired));
            } else if (!bits.equals(old.bits())) {
                next.put(name, new Context(old.version() + 1, bits, retired));
            }
        });
        return new PermissionLock(next);
    }

    /** What the permissions about to disappear are, as {@code context: permission (bit n)}. */
    public List<String> retiredBy(Map<String, List<String>> permissions) {
        var gone = new ArrayList<String>();
        permissions.forEach((name, wanted) -> {
            var old = contexts.get(name);
            for (int bit = 0; old != null && bit < old.bits().size(); bit++) {
                var owner = old.bits().get(bit);
                if (owner != null && !wanted.contains(owner)) gone.add(name + ": " + owner + " (bit " + bit + ")");
            }
        });
        return gone;
    }

    /** What makes this lock an illegal successor of a released one; empty when no bit changed hands. */
    public List<String> changesOfOwnerSince(PermissionLock released) {
        var problems = new ArrayList<String>();
        released.contexts().forEach((name, before) -> {
            var now = contexts.get(name);
            if (now == null) {
                problems.add(name + " is gone: its bits stay taken");
                return;
            }
            for (int bit = 0; bit < before.bits().size(); bit++) {
                var old = before.bits().get(bit);
                var owner = bit < now.bits().size() ? now.bits().get(bit) : null;
                if (bit >= now.bits().size()) problems.add(name + ": bit " + bit + " is gone, and " + (old == null ? "it was retired" : "it belongs to " + old));
                else if (old == null && owner != null) problems.add(name + ": bit " + bit + " was retired, and " + owner + " takes it");
                else if (old != null && owner != null && !old.equals(owner)) problems.add(name + ": bit " + bit + " belongs to " + old + ", not to " + owner);
            }
            if (now.version() < before.version() || now.version() == before.version() && !now.bits().equals(before.bits())) {
                problems.add(name + ": its permissions changed and its version is still " + now.version() + " (it was " + before.version() + ")");
            }
        });
        return problems;
    }

    /** What the applications read: only these contexts, or all of them. */
    public String permissionsJson(java.util.Collection<String> only) {
        return write(false, only);
    }

    public void write(Path modelDir) {
        try {
            Files.createDirectories(modelDir);
            Files.writeString(modelDir.resolve(FILE), write(true, contexts.keySet()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** One bit per line: two branches that take the same bit collide in git, as they should. */
    private String write(boolean withRetired, java.util.Collection<String> only) {
        ObjectNode root = JSON.createObjectNode();
        contexts.forEach((name, context) -> {
            if (!only.contains(name)) return;
            var node = root.putObject(name);
            node.put("v", context.version());
            var bits = node.putArray("bits");
            context.bits().forEach(bits::add);
            if (withRetired && !context.retired().isEmpty()) {
                var retired = node.putObject("retired");
                context.retired().forEach((bit, owner) -> retired.put(String.valueOf(bit), owner));
            }
        });
        try {
            var printer = new com.fasterxml.jackson.core.util.DefaultPrettyPrinter()
                    .withArrayIndenter(new com.fasterxml.jackson.core.util.DefaultIndenter("  ", "\n"))
                    .withObjectIndenter(new com.fasterxml.jackson.core.util.DefaultIndenter("  ", "\n"));
            return JSON.writer(printer).writeValueAsString(root) + "\n";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The lock to compare with: the file {@code -Dmodux.permissions.baseline} names (the one of the last
     * release, say), else what git has committed for this model. Empty without either.
     */
    public static Optional<PermissionLock> released(Path modelDir) {
        var named = System.getProperty("modux.permissions.baseline");
        try {
            if (named != null && !named.isBlank()) return Optional.of(parse(Files.readString(Path.of(named))));
        } catch (IOException e) {
            throw new IllegalArgumentException("the baseline " + named + " cannot be read", e);
        }
        if (modelDir == null || !Files.isDirectory(modelDir)) return Optional.empty();
        try {
            var process = new ProcessBuilder("git", "-C", modelDir.toString(), "show", "HEAD:./" + FILE)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            process.getOutputStream().close();
            var out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0 ? Optional.of(parse(out)) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty(); // no git here
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }
}
