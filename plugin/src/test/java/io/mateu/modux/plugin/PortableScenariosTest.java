package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class PortableScenariosTest {
    @TempDir Path module;
    private static final String STORE = """
            services:
            - {id: demo, name: Demo, moduleIds: [messages], targetProfile: python-fastapi}
            modules:
            - {id: messages, name: Messages, boundedContextId: notices, main: true}
            - {id: other, name: Other, boundedContextId: notices, elementIds: [mail]}
            boundedContexts:
            - {id: notices, name: Notices, useCaseIds: [mail, format]}
            models:
            - id: item
              name: Item
              fields:
              - {id: f1, name: label, basicType: true, type: string}
              - {id: f2, name: count, basicType: true, type: integer}
              - {id: f3, name: active, basicType: true, type: bool}
            useCases:
            - {id: mail, name: Mail, exposedAsRest: true, publicAccess: false}
            - id: format
              name: FormatItem
              exposedAsRest: true
              restPath: /format
              publicAccess: true
              inputModelId: item
              outputModelId: item
              scenarios:
              - id: one
                text: Keep all fields
                when: {label: " Café ", count: "-2147483648", active: "false"}
                result: {label: "synthetic result", count: "2147483647", active: "true"}
            """;
    private static final String RESPONSE = """
            {"count":2147483647, "active":true, "label":"synthetic result"}
            """;

    private final AtomicReference<String> request = new AtomicReference<>();
    private HttpServer server;

    private List<PortableScenarios.Check> plan(String yaml) throws Exception {
        var model = ModuxModel.read(Files.writeString(module.resolve("model.yaml"), yaml));
        return PortableScenarios.plan(model, model.data().services().getFirst());
    }

    private URI serve(int status, String type, String body) throws Exception {
        if (server != null) server.stop(0);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/format", exchange -> {
            try (exchange) {
                if (!exchange.getRequestMethod().equals("POST")
                        || !"application/json".equals(exchange.getRequestHeaders().getFirst("Content-Type"))) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                var bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", type);
                if (status == 307) exchange.getResponseHeaders().set("Location", "/elsewhere");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach void close() {
        if (server != null) server.stop(0);
    }

    @Test void postsExactWireTypesAndChecksBothTheAnswerAndTheNegativeProbe() throws Exception {
        var checks = plan(STORE);
        assertEquals(1, checks.size());
        var check = checks.getFirst();
        assertEquals("format/one", check.key());
        assertEquals("/v1/format", check.route());
        assertFalse(check.toString().contains("synthetic result"));
        var base = serve(200, "application/json; charset=utf-8", RESPONSE);
        check.run(base, null);
        var json = new ObjectMapper();
        assertEquals(json.readTree("""
                {"label":" Café ","count":-2147483648,"active":false}
                """), json.readTree(request.get()));
        assertThrows(PortableScenarios.Failure.class, () -> check.rejectInvalid(base, null));
        check.rejectInvalid(serve(400, "application/json", "{}"), null);
        assertEquals("{}", request.get());
    }

    @Test void scopeComesFromTheRequestAndRequiresBothDenials() throws Exception {
        var scoped = STORE.replace("publicAccess: true", "publicAccess: false\n  allowedScopes: ['modux-access:sales:sell:label']")
                .replace(" Café ", "store:palma");
        var check = plan(scoped).getFirst();
        assertEquals("store:palma", check.grant().scope());
        assertThrows(IllegalArgumentException.class, () -> plan(scoped.replace("store:palma", "*")));
        for (var profile : List.of("java-quarkus", "java-micronaut", "csharp-aspnetcore", "rust-axum", "typescript-fastify"))
            assertEquals(check.grant(), plan(scoped.replace("python-fastapi", profile)).getFirst().grant());
        assertThrows(IllegalArgumentException.class, () -> plan(scoped.replace("python-fastapi", "unknown")));
        var identity = PortableTestIdentity.create(List.of(check.grant()));
        var unguarded = serve(200, "application/json", RESPONSE);
        var wrong = assertThrows(PortableScenarios.Failure.class, () -> check.run(unguarded, identity));
        assertEquals("Expected HTTP 401, received HTTP 200", wrong.getMessage());
        var alwaysUnauthorized = serve(401, "application/json", "{}");
        var denied = assertThrows(PortableScenarios.Failure.class, () -> check.run(alwaysUnauthorized, identity));
        assertEquals("Expected HTTP 403, received HTTP 401", denied.getMessage());
    }

    @Test void rejectsAGuardThatIgnoresThePermissionBitInTheRightScope() throws Exception {
        var scoped = STORE.replace("publicAccess: true", "publicAccess: false\n  allowedScopes: ['modux-access:sales:sell:label']")
                .replace(" Café ", "store:palma");
        var check = plan(scoped).getFirst();
        var identity = PortableTestIdentity.create(List.of(check.grant()));
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/format", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                int status = switch (calls.incrementAndGet()) {
                    case 1 -> 401;
                    case 2 -> 403;
                    default -> 200;
                };
                exchange.sendResponseHeaders(status, -1);
            }
        });
        server.start();
        var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        var wrong = assertThrows(PortableScenarios.Failure.class, () -> check.run(base, identity));
        assertEquals("Expected HTTP 403, received HTTP 200", wrong.getMessage());
        assertEquals(3, calls.get());
    }

    @Test void checksEveryScenarioInAnExplicitlyAssignedModule() throws Exception {
        var split = STORE.replace("elementIds: [mail]", "elementIds: [format]")
                .replace("moduleIds: [messages]", "moduleIds: [other]")
                .replace("restPath: /format", "restPath: /format\n  apiVersion: 3")
                + STORE.substring(STORE.indexOf("  - id: one")).replace("id: one", "id: two");
        var checks = plan(split);
        assertEquals(List.of("format/one", "format/two"), checks.stream().map(PortableScenarios.Check::key).toList());
        assertEquals("/v3/format", checks.getFirst().route());
    }

    @Test void rejectsAmbiguousAndIncompleteEvidenceBeforeAnyCall() {
        for (var changed : List.of(
                STORE.replace("id: one", "id: x/y"),
                STORE.replace("useCaseIds:", "bddScenarios: [{id: pending}], useCaseIds:"),
                STORE + "  - {id: one}\n",
                STORE.replace("moduleIds: [messages]", "moduleIds: [other]"),
                STORE.replace("moduleIds: [messages]", "moduleIds: [missing]"),
                STORE.replace("publicAccess: true", "publicAccess: false"),
                STORE.replace("publicAccess: true", "publicAccess: true\n  permissionId: demo"),
                STORE.replace("/format", "//another-host/operation"),
                STORE.replace("    when:", "    given: [{eventId: fact}]\n    when:"),
                STORE.replace("    when:", "    then: [{eventId: fact}]\n    when:"),
                STORE.substring(0, STORE.indexOf("  scenarios:")),
                STORE.substring(0, STORE.indexOf("    when:")),
                STORE.replace("active: \"true\"", "enabled: \"true\""),
                STORE.replace(", active: \"true\"", ""),
                STORE.replace("active: \"true\"", "active: \"sometimes\""),
                STORE.replace(" Café ", "\u00a0\u202f"),
                STORE.replace("-2147483648", "-2147483649"),
                STORE.replace("2147483647", "2147483648"),
                STORE.replace("2147483647", "3.0"),
                STORE.replace("2147483647", "01"),
                STORE.replace("2147483647", "unparseable-private-value")
        )) {
            var failure = assertThrows(IllegalArgumentException.class, () -> plan(changed));
            assertFalse(failure.getMessage().contains("private-value"));
        }
    }

    @Test void rejectsWrongTypesExtraFieldsMalformedJsonAndOversizedResponsesWithoutEchoingValues() throws Exception {
        var check = plan(STORE).getFirst();
        for (var wrong : List.of(
                RESPONSE.replace("2147483647", "\"2147483647\""),
                RESPONSE.replace("2147483647", "2147483647.0"),
                RESPONSE.replace("true", "\"true\""),
                RESPONSE.replace("true", "false"),
                RESPONSE.replace("true", "null"),
                RESPONSE.replace("synthetic result", "wrong answer"),
                RESPONSE.replace("{", "{\"extra\":1,"),
                RESPONSE.replace("{", "{\"count\":1,"),
                "{}", RESPONSE + "{}", "{invalid", " ".repeat(1_048_576) + RESPONSE
        )) {
            var base = serve(200, "application/json", wrong);
            var failure = assertThrows(PortableScenarios.Failure.class, () -> check.run(base, null));
            assertFalse(failure.getMessage().contains("synthetic result"));
            assertNull(failure.getCause());
        }
    }

    @Test void rejectsUnexpectedMediaStatusRedirectsAndDestinations() throws Exception {
        var check = plan(STORE).getFirst();
        for (int status : List.of(201, 307, 400, 500, 501)) {
            var base = serve(status, "application/json", RESPONSE);
            var failure = assertThrows(PortableScenarios.Failure.class, () -> check.run(base, null));
            assertEquals("Expected HTTP 200, received HTTP " + status, failure.getMessage());
        }
        var base = serve(200, "text/plain", RESPONSE);
        assertThrows(PortableScenarios.Failure.class, () -> check.run(base, null));
        request.set(null);
        assertThrows(PortableScenarios.Failure.class, () -> check.run(base.resolve("/unexpected"), null));
        assertNull(request.get());
    }
}
