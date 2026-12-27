package ${project.packageName}.${module.slug}.infra.out.gateway;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;

/** Optional local durability. Never submit the business call, request, response or exception to the worker. */
final class GatewayHubTelemetry implements AutoCloseable {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(GatewayHubTelemetry.class);
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{32,256}");
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]{0,119}");
    private static final Duration TIMEOUT = Duration.ofSeconds(2);
    private final String gateway;
    private final java.util.concurrent.atomic.AtomicBoolean warned = new java.util.concurrent.atomic.AtomicBoolean();
    private final String integration;
    private final URI endpoint;
    private final String token;
    private final HttpClient client;
    private final Spool spool;
    private final AtomicLong dropped = new AtomicLong();
    private final ThreadPoolExecutor sender = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(64), Thread.ofPlatform().daemon().inheritInheritableThreadLocals(false)
                    .name("modux-hub-sender").factory(), new ThreadPoolExecutor.AbortPolicy());

    static GatewayHubTelemetry open(String gateway, Function<String, String> setting) {
        try {
            if (!Boolean.parseBoolean(setting.apply("enabled"))) { return null; }
            var endpoint = URI.create(setting.apply("endpoint"));
            var integration = setting.apply("integration-id");
            var token = setting.apply("agent-token");
            var host = endpoint.getHost();
            if (host == null || endpoint.getRawUserInfo() != null || endpoint.getRawQuery() != null
                    || endpoint.getRawFragment() != null || !"/api/events".equals(endpoint.getRawPath())
                    || !NAME.matcher(integration).matches() || !TOKEN.matcher(token).matches()
                    || endpoint.getPort() == 0 || endpoint.getPort() > 65535) { return invalidConfiguration(gateway); }
            if (!"https".equalsIgnoreCase(endpoint.getScheme())
                    && !("http".equalsIgnoreCase(endpoint.getScheme()) && java.net.InetAddress.getLoopbackAddress().getHostAddress().equals(host))) {
                return invalidConfiguration(gateway);
            }
            var result = new GatewayHubTelemetry(gateway, endpoint, integration, token, setting);
            if (result.spool != null) {
                result.sender.execute(result::drain);
            }
            return result;
        } catch (IOException | RuntimeException invalid) {
            return invalidConfiguration(gateway);
        }
    }

    private static GatewayHubTelemetry invalidConfiguration(String gateway) {
        LOG.warn("Integration Hub telemetry disabled for gateway {}. Check endpoint, integration ID, agent token and spool settings.", gateway);
        return null;
    }

    private void reportFailure() {
        long count = dropped.incrementAndGet();
        if (warned.compareAndSet(false, true) || count % 1000 == 0) {
            LOG.warn("Integration Hub telemetry dropped for gateway {}, total {}. Check capacity, storage and agent access.", gateway, count);
        }
    }

    private GatewayHubTelemetry(String gateway, URI endpoint, String integration, String token, Function<String, String> setting) throws IOException {
        this.gateway = gateway;
        this.endpoint = endpoint;
        this.integration = integration;
        this.token = token;
        this.client = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();
        sender.allowCoreThreadTimeOut(true);
        var directory = setting.apply("spool-directory");
        var capacity = setting.apply("spool-capacity");
        var tenant = setting.apply("spool-tenant");
        if (directory.isEmpty() && capacity.isEmpty() && tenant.isEmpty()) {
            this.spool = null;
        } else {
            if (!NAME.matcher(tenant).matches()) {
                throw new IOException("Missing spool tenant");
            }
            this.spool = new Spool(Path.of(directory), capacity.isEmpty() ? 4096 : Integer.parseInt(capacity),
                    String.join("\n", "v1", gateway, integration, tenant, endpoint.toASCIIString()));
        }
    }

    static <T> ResponseEntity<T> observe(GatewayHubTelemetry hub, String operation, Supplier<ResponseEntity<T>> call) {
        if (hub == null || !NAME.matcher(operation).matches()) { return call.get(); }
        long started = System.nanoTime();
        ResponseEntity<T> response = null;
        RestClientException failure = null;
        try {
            response = call.get();
            return response;
        } catch (RestClientException upstream) {
            failure = upstream;
            throw upstream;
        } finally {
            hub.offer(operation, started, response, failure);
        }
    }

    private static String outcome(ResponseEntity<?> response, RuntimeException failure) {
        if (failure instanceof ResourceAccessException io) {
            var cause = io.getMostSpecificCause();
            return cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException ? "TIMEOUT" : "TRANSPORT";
        }
        if (response == null && !(failure instanceof RestClientResponseException)) { return "UNKNOWN"; }
        int code = response != null ? response.getStatusCode().value()
                : ((RestClientResponseException) failure).getStatusCode().value();
        return switch (code / 100) {
            case 2 -> failure == null ? "" : "UNKNOWN";
            case 4 -> "UPSTREAM_4XX";
            case 5 -> "UPSTREAM_5XX";
            default -> "REJECTED";
        };
    }

    private void offer(String operation, long started, ResponseEntity<?> response, RuntimeException failure) {
        try {
            var error = outcome(response, failure);
            long duration = Math.clamp(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started), 0L, 86400000L);
            var completed = Instant.ofEpochMilli(System.currentTimeMillis());
            var report = new Report(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    operation, duration, completed, error);
            if (spool == null) {
                sender.execute(() -> {
                    if (!send(report)) {
                        reportFailure();
                    }
                });
            } else if (!spool.append(report)) {
                reportFailure();
            }
        } catch (IOException | RuntimeException ignored) {
            reportFailure();
        }
    }

    private record Report(UUID id, UUID correlation, UUID trace, String operation, long duration,
                          Instant completed, String error) {
        private static final Set<String> CODES = Set.of("", "TIMEOUT", "TRANSPORT", "UNKNOWN",
                "UPSTREAM_4XX", "UPSTREAM_5XX", "REJECTED");

        private String recordLine() {
            var data = String.join("\t", id.toString(), correlation.toString(), trace.toString(),
                    operation, Long.toString(duration), completed.toString(), error);
            var checksum = new java.util.zip.CRC32C();
            checksum.update(data.getBytes(StandardCharsets.UTF_8));
            return data + "\t" + checksum.getValue();
        }

        // Rebuild JSON only from typed, allowlisted values. Never forward arbitrary file contents.
        private static Report read(Path file) throws IOException {
            String line = Spool.readSmall(file);
            String[] parts = line.split("\t", -1);
            if (parts.length != 8 || !NAME.matcher(parts[3]).matches() || !CODES.contains(parts[6])) {
                throw new IOException("Invalid telemetry record");
            }
            long duration = Long.parseLong(parts[4]);
            if (duration < 0 || duration > 86400000L) {
                throw new IOException("Invalid duration");
            }
            var report = new Report(UUID.fromString(parts[0]), UUID.fromString(parts[1]), UUID.fromString(parts[2]),
                    parts[3], duration, Instant.parse(parts[5]), parts[6]);
            if (!line.equals(report.recordLine())) {
                throw new IOException("Telemetry record damaged");
            }
            return report;
        }

        private String json(String integration) {
            var event = """
                    {"id":"%s","integrationId":"%s","operation":"%s","correlationId":"%s","traceId":"%s","status":"%s","attempt":1,"durationMs":%d,"errorCode":"%s","occurredAt":"%s"}""";
            return String.format(Locale.ROOT, event, id, integration, operation, correlation, trace,
                    error.isEmpty() ? "delivered" : "failed", duration, error, completed);
        }
    }

    private boolean send(Report report) {
        try {
            var request = HttpRequest.newBuilder(endpoint).timeout(TIMEOUT)
                    .header("Content-Type", "application/json").header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(report.json(integration))).build();
            var result = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            result.body().close();
            // The Hub responds 200 only after commit, including for an identical duplicate.
            if (spool == null ? result.statusCode() / 100 == 2 : result.statusCode() == 200) {
                warned.set(false);
                return true;
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException ignored) {
            // Callers account for loss or retain the record for retry. Never log the exception.
        }
        return false;
    }

    private void drain() {
        int delay = 1;
        try {
            while (!sender.isShutdown()) {
                try {
                    Path head = spool.head();
                    if (send(Report.read(head))) {
                        spool.acknowledge(head);
                        if (delay > 1) {
                            LOG.info("Integration Hub telemetry resumed for gateway {}, pending {}", gateway, spool.size());
                        }
                        delay = 1;
                        continue;
                    }
                } catch (IOException | RuntimeException ignored) {
                    // Preserve the head on disk, including when a read or delete failed.
                }
                if (delay == 1 || delay == 60) {
                    LOG.warn("Integration Hub telemetry delayed for gateway {}, pending {}, dropped {}. Check disk, endpoint and access.",
                            gateway, spool.size(), dropped.get());
                }
                Thread.sleep(delay * 1000L + ThreadLocalRandom.current().nextInt(1000));
                delay = Math.min(60, delay * 2);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    /** One private, pre-provisioned POSIX volume per gateway and replica. */
    private static final class Spool implements AutoCloseable {
        private final Path directory;
        private final int capacity;
        private final FileChannel owner;
        private final ArrayDeque<Path> pending = new ArrayDeque<>();
        private long sequence;

        private Spool(Path directory, int capacity, String binding) throws IOException {
            if (!directory.isAbsolute() || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                    || !Files.getPosixFilePermissions(directory).equals(PosixFilePermissions.fromString("rwx------"))
                    || capacity < 1 || capacity > 100000 || binding.length() > 4096) {
                throw new IOException("Invalid spool configuration");
            }
            this.directory = directory;
            this.capacity = capacity;
            owner = FileChannel.open(directory.resolve("owner.lock"), StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            try {
                if (owner.tryLock() == null) {
                    throw new IOException("Spool in use");
                }
                var identity = directory.resolve("binding");
                if (!Files.exists(identity, LinkOption.NOFOLLOW_LINKS)) {
                    try (var files = Files.list(directory)) {
                        if (files.anyMatch(file -> !file.endsWith("owner.lock"))) {
                            throw new IOException("Unbound spool");
                        }
                    }
                    persist(identity, binding);
                    forceDirectory();
                }
                if (!binding.equals(readSmall(identity))) {
                    throw new IOException("Spool binding changed");
                }
                Files.deleteIfExists(directory.resolve("staging.tmp"));
                try (var files = Files.list(directory)) {
                    for (var file : files.filter(p -> !p.endsWith("binding") && !p.endsWith("owner.lock"))
                            .limit(100001).sorted().toList()) {
                        var name = directory.relativize(file).toString();
                        if (!name.matches("[0-9]{19}[.]event") || pending.size() >= 100000) {
                            throw new IOException("Unexpected spool contents");
                        }
                        sequence = Long.parseLong(name.substring(0, 19));
                        pending.add(file);
                    }
                }
            } catch (IOException | RuntimeException failure) {
                owner.close();
                throw failure;
            }
        }

        private static String readSmall(Path file) throws IOException {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 4096) {
                throw new IOException("Invalid spool file");
            }
            return Files.readString(file, StandardCharsets.UTF_8);
        }

        private void persist(Path file, String data) throws IOException {
            var staging = directory.resolve("staging.tmp");
            try (var output = FileChannel.open(staging, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                var bytes = ByteBuffer.wrap(data.getBytes(StandardCharsets.UTF_8));
                while (bytes.hasRemaining()) {
                    output.write(bytes);
                }
                output.force(true);
            }
            Files.move(staging, file, StandardCopyOption.ATOMIC_MOVE);
        }

        private void forceDirectory() throws IOException {
            try (var parent = FileChannel.open(directory, StandardOpenOption.READ)) {
                parent.force(true);
            }
        }

        synchronized boolean append(Report report) throws IOException {
            if (!owner.isOpen() || pending.size() >= capacity) {
                return false;
            }
            sequence = Math.incrementExact(sequence);
            var file = directory.resolve(String.format(Locale.ROOT, "%019d.event", sequence));
            persist(file, report.recordLine());
            pending.add(file);
            notifyAll();
            // Count the file towards the bound even if the directory sync fails after rename.
            forceDirectory();
            return true;
        }

        synchronized Path head() throws InterruptedException {
            while (pending.isEmpty() && owner.isOpen()) {
                wait();
            }
            if (!owner.isOpen()) {
                throw new InterruptedException("Closing");
            }
            return pending.getFirst();
        }

        synchronized void acknowledge(Path file) throws IOException {
            if (owner.isOpen() && file.equals(pending.getFirst())) {
                Files.delete(file);
                pending.removeFirst();
                forceDirectory();
            }
        }

        synchronized int size() {
            return pending.size();
        }

        @Override public synchronized void close() throws IOException {
            owner.close();
            notifyAll();
        }
    }

    @Override public void close() {
        sender.shutdownNow();
        client.shutdownNow();
        if (spool != null) {
            try {
                spool.close();
            } catch (IOException ignored) {
                LOG.warn("Integration Hub spool close failed for gateway {}", gateway);
            }
        }
    }
}
