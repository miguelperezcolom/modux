package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

import javax.tools.ToolProvider;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.attribute.PosixFilePermissions;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class GatewayHubTelemetryTest {
    @Autowired CommonFileRepository store;
    @Autowired GenerateCodeUseCase generator;

    @Test
    void generatedAdapterPublishesOnlyMetadataAndPreservesUpstreamResults(@TempDir Path temp, CapturedOutput logs) throws Exception {
        var spec = Files.writeString(temp.resolve("spec.yaml"), """
                projects:
                - {id: p, name: Shop, packageName: com.example.shop, outputPath: generated, serviceIds: [svc]}
                services:
                - {id: svc, name: Sales, port: 8101, moduleIds: [mod], gatewayIds: [gw, public-api, basic, keyed, oauth]}
                boundedContexts:
                - {id: bc, name: Orders}
                modules:
                - {id: mod, name: Orders, boundedContextId: bc, main: true}
                models:
                - id: order
                  name: OrderRequest
                  fields:
                  - {id: code, name: code, basicType: true, type: string}
                - id: receipt
                  name: Receipt
                  fields:
                  - {id: confirmation, name: confirmation, basicType: true, type: string}
                gateways:
                - id: gw
                  name: Shipping
                  baseUrl: https://example.invalid
                  authType: BearerToken
                  operations:
                  - {id: submit, name: submitOrder, httpMethod: POST, path: /private-orders, inputModelId: order}
                  - {id: fetch, name: fetchReceipt, httpMethod: GET, path: /private-receipt, outputModelId: receipt}
                - id: public-api
                  name: Catalog
                  authType: None
                  baseUrl: https://example.invalid
                  operations: [{id: list, name: listProducts, httpMethod: GET, path: /products}]
                - id: basic
                  name: Billing
                  authType: Basic
                  baseUrl: https://example.invalid
                  operations: [{id: bill, name: billCustomer, httpMethod: POST, path: /billing}]
                - id: keyed
                  name: Inventory
                  authType: ApiKey
                  authApiKeyHeaderName: X-API-Key
                  baseUrl: https://example.invalid
                  operations: [{id: count, name: countStock, httpMethod: GET, path: /stock}]
                - id: oauth
                  name: Partner
                  authType: OAuth2ClientCredentials
                  authOAuth2TokenUrl: https://example.invalid/token
                  baseUrl: https://example.invalid
                  operations: [{id: notify, name: notifyPartner, httpMethod: POST, path: /notifications}]
                """);
        store.loadFrom(spec.toString());
        var output = temp.resolve("generated");
        generator.handle(new GenerateCodeCommand("p", output.toString(), null, true));
        var args = new ArrayList<String>();
        args.add("-d");
        args.add(temp.toString());
        args.add("-processor");
        args.add("lombok.launch.AnnotationProcessorHider$AnnotationProcessor");
        try (var files = Files.walk(output)) {
            files.filter(p -> p.toString().endsWith("Gateway.java") || p.toString().endsWith("GatewayImpl.java")
                    || p.endsWith("GatewayHubTelemetry.java") || (p.toString().contains("/application/out/gateway/dto/")
                    && p.toString().endsWith(".java"))).forEach(p -> args.add(p.toString()));
        }
        for (String name : java.util.List.of("Shipping", "Catalog", "Billing", "Inventory", "Partner")) {
            assertThat(args).anyMatch(file -> file.endsWith(name + "GatewayImpl.java"));
        }
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new))).isZero();
        try (var loader = new URLClassLoader(new URL[]{temp.toUri().toURL()}, getClass().getClassLoader())) {
            var adapter = loader.loadClass("com.example.shop.orders.infra.out.gateway.ShippingGatewayImpl")
                    .getConstructor(RestTemplate.class).newInstance(new RestTemplate());
            exercise(adapter);
            var warnings = logs.getAll().lines().filter(line -> line.contains("Integration Hub telemetry")).toList();
            assertThat(warnings).hasSize(3);
            assertThat(warnings.getFirst()).contains("disabled for gateway shipping");
            assertThat(warnings.getLast()).contains("dropped for gateway shipping");
            assertThat(String.join(" ", warnings)).doesNotContain("private", "synthetic", "example.invalid", "Exception");
            // Also support configuration adapters which use null for absent optional settings.
            var type = loader.loadClass("com.example.shop.orders.infra.out.gateway.GatewayHubTelemetry");
            var settings = java.util.Map.of("enabled", "true", "agent-token", AGENT,
                    "integration-id", "orders.shipping", "endpoint", "https://example.invalid/api/events");
            java.util.function.Function<String, String> read = settings::get;
            try (AutoCloseable memory = ReflectionTestUtils.invokeMethod(type, "open", "shipping", read)) {
                assertThat(memory).isNotNull();
                assertThat(ReflectionTestUtils.getField(memory, "spool")).isNull();
            }
            if (Files.getFileStore(temp).supportsFileAttributeView("posix")) {
                exerciseDurability(adapter, temp, logs);
            }
        }
    }

    private record Report(String auth, String body) {}

    private void exercise(Object adapter) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var base = "http://127.0.0.1:" + server.getAddress().getPort();
        var reports = new LinkedBlockingQueue<Report>();
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        server.createContext("/private-orders", request -> {
            try (request) {
                request.getRequestBody().readAllBytes();
                request.sendResponseHeaders(calls.incrementAndGet() == 3 ? 503 : 204, -1);
            }
        });
        server.createContext("/private-receipt", request -> {
            try (request) {
                var response = "{\"confirmation\":\"private-response\"}".getBytes(StandardCharsets.UTF_8);
                request.getResponseHeaders().set("Content-Type", "application/json");
                request.sendResponseHeaders(200, response.length);
                request.getResponseBody().write(response);
            }
        });
        server.createContext("/api/events", request -> {
            try (request) {
                reports.add(new Report(request.getRequestHeaders().getFirst("Authorization"),
                        new String(request.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
                request.sendResponseHeaders(503, -1);
            }
        });
        var executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.start();
        try {
            var prefix = "modux.gateway.shipping.";
            var env = new MockEnvironment().withProperty(prefix + "bearer-token", "private-upstream")
                    .withProperty(prefix + "hub.integration-id", "orders.shipping")
                    .withProperty(prefix + "hub.agent-token", "synthetic_agent_0123456789abcdef01234567")
                    .withProperty(prefix + "hub.endpoint", base + "/api/events");
            ReflectionTestUtils.setField(adapter, "environment", env);
            ReflectionTestUtils.setField(adapter, "baseUrl", base);
            ReflectionTestUtils.invokeMethod(adapter, "configureHub");
            assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNull();
            ReflectionTestUtils.invokeMethod(adapter, "submitOrder", "private-disabled");
            env.setProperty(prefix + "hub.enabled", "true");
            env.setProperty(prefix + "hub.endpoint", "http://example.invalid/api/events");
            ReflectionTestUtils.invokeMethod(adapter, "configureHub");
            assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNull();
            env.setProperty(prefix + "hub.endpoint", base + "/api/events");
            env.setProperty(prefix + "hub.agent-token", "private-malformed-token");
            ReflectionTestUtils.invokeMethod(adapter, "configureHub");
            assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNull();
            env.setProperty(prefix + "hub.agent-token", "synthetic_agent_0123456789abcdef01234567");
            ReflectionTestUtils.invokeMethod(adapter, "configureHub");
            var hub = ReflectionTestUtils.getField(adapter, "hub");
            var sender = (ThreadPoolExecutor) ReflectionTestUtils.getField(hub, "sender");
            assertThat(sender.getQueue().remainingCapacity()).isEqualTo(64);
            ReflectionTestUtils.invokeMethod(adapter, "submitOrder", "private-customer");
            var first = reports.poll(5, TimeUnit.SECONDS);
            assertThat(first).isNotNull();
            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(adapter, "submitOrder", "private-error"))
                    .isInstanceOf(HttpServerErrorException.ServiceUnavailable.class);
            // The Hub has not answered the first report, but both business calls already returned.
            assertThat(sender.getQueue()).hasSize(1);
            release.countDown();
            var second = reports.poll(5, TimeUnit.SECONDS);
            assertThat(second).isNotNull();
            var ids = new HashSet<String>();
            for (var report : java.util.List.of(first, second)) {
                assertThat(report.auth()).isEqualTo("Bearer synthetic_agent_0123456789abcdef01234567");
                assertThat(report.body()).doesNotContain("private", "synthetic_agent_0123456789abcdef01234567", base, "Exception");
                var json = new ObjectMapper().readTree(report.body());
                assertThat(json.size()).isEqualTo(10);
                for (String key : java.util.List.of("id", "traceId", "correlationId")) {
                    assertThat(ids.add(UUID.fromString(json.get(key).asText()).toString())).isTrue();
                }
                assertThat(json.get("operation").asText()).isEqualTo("submitOrder");
                assertThat(json.get("integrationId").asText()).isEqualTo("orders.shipping");
                assertThat(json.get("status").asText()).isEqualTo(report == first ? "delivered" : "failed");
                assertThat(json.get("errorCode").asText()).isEqualTo(report == first ? "" : "UPSTREAM_5XX");
                assertThat(json.get("durationMs").asLong()).isBetween(0L, 86400000L);
                assertThat(json.get("attempt").asInt()).isEqualTo(1);
                assertThat(Instant.parse(json.get("occurredAt").asText())).isBeforeOrEqualTo(Instant.now());
            }
            assertThat(calls.get()).isEqualTo(3);
            // Force saturation without waiting for network timeouts. The response is still returned
            // and the discarded event never reaches the Hub, even after the queue drains.
            var busy = new CountDownLatch(1);
            var drain = new CountDownLatch(1);
            sender.execute(() -> {
                busy.countDown();
                try {
                    drain.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            });
            assertThat(busy.await(5, TimeUnit.SECONDS)).isTrue();
            for (int i = 0; i < 64; i++) sender.execute(() -> {});
            try {
                var receipt = ReflectionTestUtils.invokeMethod(adapter, "fetchReceipt");
                assertThat(ReflectionTestUtils.<String>invokeMethod(receipt, "confirmation")).isEqualTo("private-response");
                assertThat(sender.getQueue().remainingCapacity()).isZero();
            } finally {
                drain.countDown();
            }
            sender.shutdown();
            assertThat(sender.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
            assertThat(reports).isEmpty();
        } finally {
            release.countDown();
            ReflectionTestUtils.invokeMethod(adapter, "stopHub");
            server.stop(0);
            executor.shutdownNow();
        }
    }

    private static final String PREFIX = "modux.gateway.shipping.";
    private static final String AGENT = "synthetic_agent_0123456789abcdef01234567";

    private static void configure(Object adapter, Path spool, String base, String tenant) {
        var env = new MockEnvironment().withProperty(PREFIX + "bearer-token", "private-upstream")
                .withProperty(PREFIX + "hub.integration-id", "orders.shipping")
                .withProperty(PREFIX + "hub.enabled", "true")
                .withProperty(PREFIX + "hub.agent-token", AGENT)
                .withProperty(PREFIX + "hub.endpoint", base + "/api/events")
                .withProperty(PREFIX + "hub.spool-directory", spool.toString())
                .withProperty(PREFIX + "hub.spool-capacity", "2")
                .withProperty(PREFIX + "hub.spool-tenant", tenant);
        ReflectionTestUtils.setField(adapter, "environment", env);
        ReflectionTestUtils.setField(adapter, "baseUrl", base);
        ReflectionTestUtils.invokeMethod(adapter, "configureHub");
    }

    /** The parent stops this process while its first telemetry receipt is still in flight. */
    public static class Producer {
        public static void main(String[] args) throws Exception {
            Object adapter = Class.forName("com.example.shop.orders.infra.out.gateway.ShippingGatewayImpl")
                    .getConstructor(RestTemplate.class).newInstance(new RestTemplate());
            configure(adapter, Path.of(args[0]), args[1], "sample");
            assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNotNull();
            // The parent's later probe checks that neither rejection released our OS lock.
            var other = adapter.getClass().getConstructor(RestTemplate.class).newInstance(new RestTemplate());
            configure(other, Path.of(args[0]), args[1], "sample");
            assertThat(ReflectionTestUtils.getField(other, "hub")).isNull();
            System.gc();
            configure(other, Path.of(args[0]).resolve("."), args[1], "sample");
            assertThat(ReflectionTestUtils.getField(other, "hub")).isNull();
            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(adapter, "submitOrder", "private-failed"))
                    .isInstanceOf(HttpServerErrorException.ServiceUnavailable.class);
            ReflectionTestUtils.invokeMethod(adapter, "submitOrder", "private-success");
            ReflectionTestUtils.invokeMethod(adapter, "submitOrder", "private-overflow");
            new CountDownLatch(1).await(30, TimeUnit.SECONDS);
        }
    }

    private static long depth(Path spool) throws Exception {
        try (var files = Files.list(spool)) {
            return files.filter(file -> file.toString().endsWith(".event")).count();
        }
    }

    // The smoke script supplies a disposable real Hub. Maven alone uses a local receipt double.
    private static boolean accepted(String body, boolean duplicate, HttpClient client) throws Exception {
        if (!Boolean.getBoolean("modux.gatewaySmoke")) return true;
        int port = Integer.parseInt(System.getenv("MODUX_GATEWAY_SMOKE_PORT"));
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/events"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + System.getenv("MODUX_GATEWAY_SMOKE_AGENT"))
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var result = client.send(request, HttpResponse.BodyHandlers.ofString());
        return result.statusCode() == 200 && result.body().equals("{\"duplicate\":" + duplicate + "}");
    }

    private static void exerciseDurability(Object adapter, Path temp, CapturedOutput logs) throws Exception {
        var spool = Files.createDirectory(temp.resolve("spool"),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        Files.writeString(spool.resolve("staging.tmp"), "interrupted initial binding");
        var gauge = new javax.management.ObjectName("io.modux.hub:type=Spool,directory="
                + javax.management.ObjectName.quote(spool.toRealPath().toString()));
        var registry = java.lang.management.ManagementFactory.getPlatformMBeanServer();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var base = "http://127.0.0.1:" + server.getAddress().getPort();
        var reports = new LinkedBlockingQueue<String>();
        var business = new AtomicInteger();
        var restarted = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var executor = Executors.newVirtualThreadPerTaskExecutor();
        var client = HttpClient.newHttpClient();
        server.setExecutor(executor);
        server.createContext("/private-orders", request -> {
            try (request) {
                request.getRequestBody().readAllBytes();
                request.sendResponseHeaders(business.incrementAndGet() == 1 ? 503 : 204, -1);
            }
        });
        server.createContext("/api/events", request -> {
            try (request) {
                var body = new String(request.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (!("Bearer " + AGENT).equals(request.getRequestHeaders().getFirst("Authorization"))) {
                    reports.add("Bad agent binding");
                    return;
                }
                int call = calls.incrementAndGet();
                if (call != 2 && !accepted(body, call == 3, client)) {
                    reports.add("Unexpected receipt");
                    return;
                }
                reports.add(body);
                if (call == 1) {
                    restarted.await(10, TimeUnit.SECONDS);
                    return;
                }
                // A proxy's acceptance pending commit must not dequeue the record.
                request.sendResponseHeaders(call == 2 ? 202 : 200, -1);
            } catch (Exception failure) {
                reports.add("Relay failed");
            }
        });
        server.start();
        try {
            var java = Path.of(System.getProperty("java.home"), "bin", "java");
            var child = new ProcessBuilder(java.toString(), "-cp", temp + System.getProperty("path.separator")
                    + System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                    Producer.class.getName(), spool.toString(), base).redirectErrorStream(true)
                    .redirectOutput(temp.resolve("sender.log").toFile()).start();
            String first;
            try {
                first = reports.poll(15, TimeUnit.SECONDS);
                assertThat(first).isNotNull().contains("UPSTREAM_5XX").doesNotContain("private", AGENT);
                for (int i = 0; i < 100 && !Files.readString(temp.resolve("sender.log")).contains("dropped"); i++) {
                    Thread.sleep(10);
                }
                assertThat(Files.readString(temp.resolve("sender.log"))).contains("dropped").doesNotContain("private", AGENT);
                assertThat(depth(spool)).isEqualTo(2);
                try (var files = Files.list(spool)) {
                    for (var file : files.toList()) {
                        assertThat(Files.readString(file)).doesNotContain("private", "Bearer ", AGENT);
                    }
                }
                configure(adapter, spool, base, "sample");
                assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNull();
            } finally {
                child.destroyForcibly();
                assertThat(child.waitFor(5, TimeUnit.SECONDS)).isTrue();
            }
            restarted.countDown();
            configure(adapter, spool, base, "other-tenant");
            assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNull();
            configure(adapter, spool, base, "sample");
            assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNotNull();
            assertThat(reports.poll(5, TimeUnit.SECONDS)).isEqualTo(first);
            assertThat(reports.poll(5, TimeUnit.SECONDS)).isEqualTo(first);
            assertThat(logs.getAll()).contains("pending 2, dropped 0, HTTP 202");
            assertThat(reports.poll(5, TimeUnit.SECONDS)).contains("delivered").doesNotContain("private", AGENT);
            for (int i = 0; i < 100 && depth(spool) != 0; i++) Thread.sleep(10);
            assertThat(depth(spool)).isZero();
            assertThat(business.get()).isEqualTo(3);
            assertThat(reports).isEmpty();
            assertThat(registry.getAttribute(gauge, "Pending")).isEqualTo(0);
            try (var isolated = new URLClassLoader(new URL[]{temp.toUri().toURL()}, GatewayHubTelemetryTest.class.getClassLoader())) {
                var other = isolated.loadClass(adapter.getClass().getName())
                        .getConstructor(RestTemplate.class).newInstance(new RestTemplate());
                assertThat(other.getClass()).isNotEqualTo(adapter.getClass());
                configure(other, spool.resolve("."), base, "sample");
                assertThat(ReflectionTestUtils.getField(other, "hub")).isNull();
            }
            assertThat(registry.isRegistered(gauge)).isTrue();
            ReflectionTestUtils.invokeMethod(adapter, "stopHub");
            assertThat(registry.isRegistered(gauge)).isFalse();
            Files.setPosixFilePermissions(spool, PosixFilePermissions.fromString("rwxr-x---"));
            configure(adapter, spool, base, "sample");
            assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNull();
            Files.setPosixFilePermissions(spool, PosixFilePermissions.fromString("rwx------"));
            var corrupt = Files.writeString(spool.resolve("0000000000000000003.event"),
                    UUID.randomUUID() + "\t" + UUID.randomUUID() + "\t" + UUID.randomUUID()
                            + "\tsubmitOrder\t0\t2026-01-01T00:00:00Z\t\tinvalid-checksum");
            var staging = Files.writeString(spool.resolve("staging.tmp"), "uncommitted");
            configure(adapter, spool, base, "sample");
            assertThat(ReflectionTestUtils.getField(adapter, "hub")).isNotNull();
            for (int i = 0; i < 100 && !logs.getAll().contains("pending 1, dropped 0"); i++) Thread.sleep(10);
            assertThat(logs.getAll()).contains("pending 1, dropped 0").doesNotContain("invalid-checksum");
            assertThat(registry.getAttribute(gauge, "Pending")).isEqualTo(1);
            assertThat(corrupt).exists();
            assertThat(staging).doesNotExist();
            assertThat(reports).isEmpty();
        } finally {
            restarted.countDown();
            ReflectionTestUtils.invokeMethod(adapter, "stopHub");
            server.stop(0);
            executor.shutdownNow();
            client.shutdownNow();
        }
    }
}
