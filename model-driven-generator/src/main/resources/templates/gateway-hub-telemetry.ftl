package ${project.packageName}.${module.slug}.infra.out.gateway;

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

/** Best effort only. Never submit the business call, request, response or exception to the worker. */
final class GatewayHubTelemetry implements AutoCloseable {
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]{0,119}");
    private static final Duration TIMEOUT = Duration.ofSeconds(2);
    private final String integration;
    private final URI endpoint;
    private final String token;
    private final HttpClient client;
    private final ThreadPoolExecutor sender = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(64), Thread.ofPlatform().daemon().inheritInheritableThreadLocals(false)
                    .name("modux-hub-sender").factory(), new ThreadPoolExecutor.DiscardPolicy());

    static GatewayHubTelemetry open(Function<String, String> setting) {
        try {
            if (!Boolean.parseBoolean(setting.apply("enabled"))) return null;
            var endpoint = URI.create(setting.apply("endpoint"));
            var integration = setting.apply("integration-id");
            var token = setting.apply("agent-token");
            var host = endpoint.getHost();
            if (host == null || endpoint.getRawUserInfo() != null || endpoint.getRawQuery() != null
                    || endpoint.getRawFragment() != null || !"/api/events".equals(endpoint.getRawPath())
                    || !NAME.matcher(integration).matches() || token.isBlank()) return null;
            if (!"https".equalsIgnoreCase(endpoint.getScheme())
                    && !("http".equalsIgnoreCase(endpoint.getScheme()) && "127.0.0.1".equals(host))) return null;
            return new GatewayHubTelemetry(endpoint, integration, token);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private GatewayHubTelemetry(URI endpoint, String integration, String token) {
        this.endpoint = endpoint;
        this.integration = integration;
        this.token = token;
        this.client = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();
        sender.allowCoreThreadTimeOut(true);
    }

    static <T> ResponseEntity<T> observe(GatewayHubTelemetry hub, String operation, Supplier<ResponseEntity<T>> call) {
        if (hub == null || !NAME.matcher(operation).matches()) return call.get();
        long started = System.nanoTime();
        ResponseEntity<T> response;
        try {
            response = call.get();
        } catch (RuntimeException failure) {
            hub.offer(operation, started, null, failure);
            throw failure;
        }
        hub.offer(operation, started, response, null);
        return response;
    }

    private static String outcome(ResponseEntity<?> response, RuntimeException failure) {
        if (failure instanceof ResourceAccessException io) {
            var cause = io.getMostSpecificCause();
            return cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException ? "TIMEOUT" : "TRANSPORT";
        }
        if (response == null && !(failure instanceof RestClientResponseException)) return "UNKNOWN";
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
            sender.execute(() -> send(operation, duration, completed, error));
        } catch (RuntimeException ignored) {
            // Telemetry must not change the result of a business call.
        }
    }

    private void send(String operation, long duration, Instant completed, String error) {
        try {
            // Both names use the ASCII allowlist. All other fields are constants or generated here.
            var event = """
                    {"id":"%s","integrationId":"%s","operation":"%s","correlationId":"%s","traceId":"%s",
                     "status":"%s","attempt":1,"durationMs":%d,"errorCode":"%s","occurredAt":"%s"}
                    """;
            var body = String.format(java.util.Locale.ROOT, event, UUID.randomUUID(), integration, operation,
                    UUID.randomUUID(), UUID.randomUUID(), error.isEmpty() ? "delivered" : "failed", duration, error, completed);
            var request = HttpRequest.newBuilder(endpoint).timeout(TIMEOUT)
                    .header("Content-Type", "application/json").header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            // The Hub has no response data we need. Close immediately after receiving headers.
            try (var ignored = client.send(request, HttpResponse.BodyHandlers.ofInputStream()).body()) {
                // No retries, including non-2xx responses.
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (java.io.IOException | RuntimeException ignored) {
            // Do not log request details, exceptions or credentials.
        }
    }

    @Override public void close() {
        sender.shutdownNow();
        client.shutdownNow();
    }
}
