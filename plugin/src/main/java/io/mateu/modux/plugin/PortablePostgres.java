package io.mateu.modux.plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** One disposable database per durable service. Never connect to a configured Docker context or database. */
final class PortablePostgres implements AutoCloseable {
    private static final String LOCAL = "127.0.0.1";
    private static final String USER = "postgres";
    private final String name = "modux-verify-" + UUID.randomUUID();
    private final Docker docker;
    private boolean created;

    @FunctionalInterface
    interface Docker {
        Result run(List<String> arguments, Map<String, String> environment, Path input)
                throws IOException, InterruptedException;
    }

    record Result(int status, String output) {
        String checked() throws IOException {
            if (status != 0) throw new IOException("Local PostgreSQL command failed");
            return output;
        }
    }

    PortablePostgres() { this(PortablePostgres::execute); }

    PortablePostgres(Docker docker) { this.docker = docker; }

    /** Caller owns cleanup from before the first Docker command until the service stops. */
    Map<String, String> start(Path sql) throws IOException, InterruptedException {
        return start(sql, USER);
    }

    Map<String, String> start(Path sql, String database) throws IOException, InterruptedException {
        if (database == null || !database.matches("[a-z][a-z0-9_-]{0,62}") ||
                database.equals("template0") || database.equals("template1"))
            throw new IllegalArgumentException("Expected a portable database slug");
        var bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        var password = HexFormat.of().formatHex(bytes);
        created = true; // Even a timed-out create may have reached the daemon.
        docker.run(List.of("create", "--pull=never", "--name", name, "--publish", LOCAL + "::5432",
                "--env", "POSTGRES_PASSWORD", "postgres:17"), Map.of("POSTGRES_PASSWORD", password), null).checked();
        docker.run(List.of("start", name), Map.of(), null).checked();
        var binding = docker.run(List.of("port", name, "5432/tcp"), Map.of(), null).checked().strip();
        if (!binding.matches("127[.]0[.]0[.]1:[1-9][0-9]{0,4}"))
            throw new IOException("Unexpected PostgreSQL binding");
        var port = binding.substring(LOCAL.length() + 1);
        if (Integer.parseInt(port) > 65535) throw new IOException("Invalid PostgreSQL port");
        // The temporary initdb server listens on a Unix socket only.
        long start = System.nanoTime();
        while (docker.run(List.of("exec", name, "pg_isready", "-h", LOCAL, "-t", "1", "-U", USER),
                Map.of(), null).status() != 0) {
            if (System.nanoTime() - start > Duration.ofSeconds(30).toNanos())
                throw new IOException("Local PostgreSQL startup timed out");
            Thread.sleep(250);
        }
        if (!USER.equals(database))
            docker.run(List.of("exec", name, "createdb", "-U", USER, "--", database), Map.of(), null).checked();
        docker.run(List.of("exec", "-i", name, "psql", "-1", "-X", "-v", "ON_ERROR_STOP=1",
                "-U", USER, "-d", database, "-f", "-"), Map.of(), sql).checked();
        return Map.of("PGHOST", LOCAL, "PGPORT", port, "PGUSER", USER, "PGDATABASE", database, "PGPASSWORD", password);
    }

    private static Result execute(List<String> arguments, Map<String, String> env, Path input)
            throws IOException, InterruptedException {
        var command = new ArrayList<>(List.of("docker", "--host", "unix:///var/run/docker.sock"));
        command.addAll(arguments);
        var builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().keySet().removeIf(k -> !k.equals("PATH"));
        builder.environment().putAll(env);
        if (input != null) builder.redirectInput(input.toFile());
        boolean readPort = arguments.getFirst().equals("port");
        if (!readPort) builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        var process = builder.start();
        try {
            process.getOutputStream().close();
            if (!process.waitFor(15, TimeUnit.SECONDS)) throw new IOException("Local Docker command timed out");
            var result = readPort ? new String(process.getInputStream().readNBytes(128), StandardCharsets.US_ASCII) : "";
            return new Result(process.exitValue(), result);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
            process.getInputStream().close();
        }
    }

    @Override public void close() throws IOException {
        if (!created) return;
        boolean interrupted = Thread.interrupted();
        try {
            docker.run(List.of("rm", "--force", "--volumes", name), Map.of(), null).checked();
            created = false;
        } catch (InterruptedException stopped) {
            interrupted = true;
            throw new IOException("Local PostgreSQL cleanup interrupted");
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
