package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.PortableBackend;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

/**
 * Builds a trusted portable service in a private, disposable directory. An earlier build, an old
 * hook in another profile and an unreviewed proposal must never supply evidence for this run.
 * Custom helpers belong in the active custom tree. Dependencies must be declared in the build
 * files. No command, executable or environment variable is taken from the model or manifest.
 */
final class PortableRuntime implements AutoCloseable {
    /** Only fixed diagnostics and numeric exit statuses may reach a verification report. */
    static final class Failure extends IOException {
        private Failure(String message) { super(message); }
    }

    private static final Set<String> ENVIRONMENT = Set.of("PATH", "HOME", "USERPROFILE", "TMP", "TEMP",
            "TMPDIR", "SYSTEMROOT", "WINDIR", "PATHEXT", "LOCALAPPDATA", "APPDATA", "LANG", "LC_ALL",
            "JAVA_HOME", "DOTNET_ROOT", "CARGO_HOME", "RUSTUP_HOME");
    private static final String LOOPBACK = "127.0.0.1";
    final Path work;
    private String profile;
    private Path source;
    private Map<Path, String> inputs;
    private final Map<String, String> serviceEnvironment = new HashMap<>();
    private boolean durable;
    private PortablePostgres postgres;
    private Process child;
    private int port;

    private final Thread shutdown = Thread.ofPlatform().name("modux-portable-cleanup").unstarted(() -> {
        try {
            close();
        } catch (IOException ignored) {
            // Best effort when Maven is already shutting down.
        }
    });
    private boolean closed;

    PortableRuntime() throws IOException {
        this.work = Files.createTempDirectory("modux-runtime-");
        Runtime.getRuntime().addShutdownHook(shutdown);
    }

    static PortableRuntime start(String profile, Path serviceDir, boolean offline, PortableTestIdentity identity, boolean durable) throws Exception {
        var runtime = new PortableRuntime();
        try {
            runtime.prepare(profile, serviceDir, durable);
            if (durable) runtime.startPostgres();
            var command = runtime.build(profile, serviceDir.getFileName().toString(), offline);
            if (identity != null) runtime.serviceEnvironment.putAll(identity.environment(runtime.work));
            runtime.serve(command, Duration.ofSeconds(60));
            return runtime;
        } catch (Exception failure) {
            try {
                runtime.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    URI baseUri() {
        return URI.create("http://" + LOOPBACK + ":" + port);
    }

    boolean alive() {
        return child != null && child.isAlive();
    }

    void prepare(String profile, Path source) throws IOException {
        prepare(profile, source, false);
    }

    private synchronized void startPostgres() throws IOException, InterruptedException {
        if (closed) throw new Failure("Portable runtime unavailable");
        postgres = new PortablePostgres();
        try {
            serviceEnvironment.putAll(postgres.start(work.resolve("durable.sql")));
        } catch (IOException unavailable) {
            throw new Failure("Cannot prepare disposable PostgreSQL. Check local Docker at /var/run/docker.sock, cached postgres:17 and durable.sql.");
        }
    }

    void prepare(String profile, Path source, boolean durable) throws IOException {
        this.durable = durable;
        this.profile = profile;
        this.source = source;
        inputs = snapshot(profile, source, work);
    }

    /** Re-read the same set of inputs, including any new lock files and custom helpers. */
    void verifySources() throws IOException {
        if (inputs == null || !inputs.equals(snapshot(profile, source, null)))
            throw new Failure("Portable sources changed during verification. Run again.");
    }

    private Map<Path, String> snapshot(String profile, Path source, Path work) throws IOException {
        var hashes = new HashMap<Path, String>();
        var backend = PortableBackend.of(profile);
        var slug = source.getFileName().toString();
        if (!slug.matches("[a-z][a-z0-9-]*") || Files.isSymbolicLink(source))
            throw new Failure("Invalid portable service directory");
        for (var file : backend.files().values()) capture(hashes, source, work, Path.of(file));
        if (durable) capture(hashes, source, work, Path.of("durable.sql"));
        for (var lock : switch (profile) {
            case "rust-axum" -> List.of("Cargo.lock");
            case "typescript-fastify" -> List.of("package-lock.json");
            default -> List.<String>of();
        }) {
            if (Files.exists(source.resolve(lock), LinkOption.NOFOLLOW_LINKS)) capture(hashes, source, work, Path.of(lock));
        }
        if ("python-fastapi".equals(profile) || "typescript-fastify".equals(profile)) {
            var guard = Path.of("modux_access." + backend.extension());
            if (Files.exists(source.resolve(guard), LinkOption.NOFOLLOW_LINKS)) capture(hashes, source, work, guard);
        }
        var active = profile.equals("rust-axum") ? "rust" : profile;
        var customRoot = source.resolve(slug + "-custom");
        var custom = customRoot.resolve(active);
        if (Files.isSymbolicLink(customRoot)) throw new Failure("Linked custom source directory");
        if (Files.notExists(custom, LinkOption.NOFOLLOW_LINKS)) return hashes;
        try (var paths = Files.walk(custom)) {
            for (var file : paths.filter(p -> !Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).toList()) {
                if (!file.toString().endsWith(".pyc")) capture(hashes, source, work, source.relativize(file));
            }
        }
        return hashes;
    }

    private static void capture(Map<Path, String> hashes, Path source, Path work, Path relative) throws IOException {
        var file = source;
        for (var part : relative) {
            file = file.resolve(part);
            if (Files.isSymbolicLink(file)) throw new Failure("Linked portable source file");
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new Failure("Missing portable source file");
        try (var stream = new DigestInputStream(Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS),
                MessageDigest.getInstance("SHA-256"))) {
            if (work == null) stream.transferTo(OutputStream.nullOutputStream());
            else {
                Files.createDirectories(work.resolve(relative).getParent());
                Files.copy(stream, work.resolve(relative));
            }
            hashes.put(relative, HexFormat.of().formatHex(stream.getMessageDigest().digest()));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private List<String> build(String profile, String slug, boolean offline) throws Exception {
        return switch (profile) {
            case "java-quarkus", "java-micronaut" -> {
                run(List.of("mvn", "-B", offline ? "-o" : "-ntp", "clean", "package"));
                yield List.of("java", "-jar", profile.equals("java-quarkus")
                        ? "target/quarkus-app/quarkus-run.jar" : "target/service.jar");
            }
            case "csharp-aspnetcore" -> {
                // In offline mode any required packages must already be cached.
                if (offline) Files.writeString(work.resolve("NuGet.Config"),
                        "<configuration><packageSources><clear /></packageSources></configuration>");
                run(List.of("dotnet", "build", "Service.csproj", "--disable-build-servers"));
                yield List.of("dotnet", "bin/Debug/net10.0/Service.dll");
            }
            case "rust-axum" -> {
                var cargo = new ArrayList<>(List.of("cargo", "build", "--target-dir", "target"));
                if (offline) cargo.add("--offline");
                if (Files.exists(work.resolve("Cargo.lock"))) cargo.add("--locked");
                run(cargo);
                var binary = "modux-" + slug + (java.io.File.separatorChar == '\\' ? ".exe" : "");
                yield List.of(work.resolve("target/debug/" + binary).toString());
            }
            case "typescript-fastify" -> {
                var npm = new ArrayList<>(List.of("npm", Files.exists(work.resolve("package-lock.json")) ? "ci" : "install",
                        "--ignore-scripts", "--no-audit", "--no-fund", "--include=dev"));
                if (offline) npm.add("--offline");
                run(npm);
                run(List.of("node", "node_modules/typescript/bin/tsc", "-p", "tsconfig.json"));
                yield List.of("node", "dist/main.js");
            }
            case "python-fastapi" -> {
                var executable = System.getenv("PORTABLE_PYTHON");
                if (executable != null && !Path.of(executable).isAbsolute())
                    throw new Failure("PORTABLE_PYTHON must be absolute");
                run(List.of(executable == null ? "python3" : executable, "-m", "venv", ".venv"));
                var python = work.resolve(java.io.File.separatorChar == '\\'
                        ? ".venv/Scripts/python.exe" : ".venv/bin/python").toString();
                var pip = new ArrayList<>(List.of(python, "-m", "pip", "--disable-pip-version-check", "install",
                        "--no-input", "-r", "requirements.txt"));
                if (offline) {
                    pip.add("--no-index");
                    var wheels = System.getenv("PIP_FIND_LINKS");
                    if (wheels != null && Path.of(wheels).isAbsolute() && Files.isDirectory(Path.of(wheels)))
                        pip.add("--find-links=" + wheels);
                }
                run(pip);
                yield List.of(python, "main.py");
            }
            default -> throw new IllegalArgumentException("Unsupported portable runtime");
        };
    }

    private void run(List<String> command) throws Exception {
        launch(command);
        if (!child.waitFor(10, TimeUnit.MINUTES)) throw new Failure("Portable build timed out");
        if (child.exitValue() != 0) throw new Failure("Portable build failed at " +
                tool(command) + " (exit " + child.exitValue() + ")");
    }

    private String tool(List<String> command) {
        if (port != 0) return "service";
        return switch (command.getFirst()) {
            case "mvn", "npm", "node", "cargo", "dotnet" -> command.getFirst();
            default -> "Python";
        };
    }

    private synchronized void launch(List<String> command) throws IOException {
        if (closed || alive()) throw new Failure("Portable runtime unavailable");
        var builder = new ProcessBuilder(command).directory(work.toFile())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        var environment = builder.environment();
        environment.keySet().removeIf(k -> !ENVIRONMENT.contains(k.toUpperCase(java.util.Locale.ROOT)));
        environment.put("DOTNET_CLI_TELEMETRY_OPTOUT", "1");
        environment.put("DOTNET_CLI_WORKLOAD_UPDATE_NOTIFY_DISABLE", "1");
        if (port != 0) {
            environment.put("PORT", Integer.toString(port));
            environment.putAll(serviceEnvironment);
        }
        try {
            child = builder.start();
            child.getOutputStream().close();
        } catch (IOException unavailable) {
            throw new Failure("Cannot start " + tool(command) + ". Check the runtime toolchain.");
        }
    }

    void serve(List<String> command, Duration timeout) throws IOException, InterruptedException {
        try (var socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress(LOOPBACK, 0));
            port = socket.getLocalPort();
        }
        launch(command);
        var start = System.nanoTime();
        while (System.nanoTime() - start < timeout.toNanos()) {
            if (!alive()) throw new Failure("Service stopped before readiness");
            if (listening() && !child.waitFor(150, TimeUnit.MILLISECONDS) && listening()) return;
            Thread.sleep(100);
        }
        throw new Failure("Portable service startup timed out");
    }

    private boolean listening() {
        try (var socket = new Socket(Proxy.NO_PROXY)) {
            socket.connect(new InetSocketAddress(LOOPBACK, port), 250);
            return true;
        } catch (IOException unavailable) {
            return false;
        }
    }

    @Override public synchronized void close() throws IOException {
        if (closed) return;
        closed = true;
        try {
            if (alive()) {
                var tree = new ArrayList<>(child.descendants().toList());
                tree.add(child.toHandle());
                tree.forEach(ProcessHandle::destroyForcibly);
                try {
                    // Cleanup must run even when the caller interrupted Maven.
                    CompletableFuture.allOf(tree.stream().map(ProcessHandle::onExit).toArray(CompletableFuture[]::new))
                            .orTimeout(5, TimeUnit.SECONDS).join();
                } catch (CompletionException timeout) {
                    throw new Failure("Portable process did not stop");
                }
            }
            // Reject evidence from another listener that obtained the port before startup.
            if (port != 0 && listening()) throw new Failure("Verification port still in use");
        } finally {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdown);
            } catch (IllegalStateException shuttingDown) {
                // Shutdown hooks are running.
            }
            try (var database = postgres; var paths = Files.walk(work)) {
                for (var file : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }
}
