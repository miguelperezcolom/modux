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
import java.net.URL;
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
            if (Boolean.getBoolean("modux.gatewaySmoke")) {
                ReflectionTestUtils.invokeMethod(adapter, "stopHub");
                calls.set(2); // The next two calls return 503 and 204 respectively.
                sendToRealHub(adapter, env, prefix);
            }
        } finally {
            release.countDown();
            ReflectionTestUtils.invokeMethod(adapter, "stopHub");
            server.stop(0);
            executor.shutdownNow();
        }
    }

    // Invoked only by integration-hub/gateway-smoke.mjs against its disposable loopback server.
    private void sendToRealHub(Object adapter, MockEnvironment env, String prefix) throws Exception {
        int port = Integer.parseInt(System.getenv("MODUX_GATEWAY_SMOKE_PORT"));
        env.setProperty(prefix + "hub.endpoint", "http://127.0.0.1:" + port + "/api/events");
        env.setProperty(prefix + "hub.agent-token", System.getenv("MODUX_GATEWAY_SMOKE_AGENT"));
        ReflectionTestUtils.invokeMethod(adapter, "configureHub");
        var hub = ReflectionTestUtils.getField(adapter, "hub");
        var sender = (ThreadPoolExecutor) ReflectionTestUtils.getField(hub, "sender");
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(adapter, "submitOrder", "private-failed"))
                .isInstanceOf(HttpServerErrorException.ServiceUnavailable.class);
        var sent = new CountDownLatch(1);
        sender.execute(sent::countDown);
        assertThat(sent.await(5, TimeUnit.SECONDS)).isTrue();
        ReflectionTestUtils.invokeMethod(adapter, "submitOrder", "private-success");
        sender.shutdown();
        assertThat(sender.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
    }
}
