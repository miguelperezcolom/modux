package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.gateway.vo.GatewayAuthType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayTestBehaviourEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The test double of an external system, from what the model already says about it: its gateway
 * (operations, paths, auth) and the models of what it answers. A WireMock mappings file that
 * demands what the real one would — the token of its OAuth2 flow, its API-key header — and answers
 * each operation with a sample of its output model, unless the gateway declares otherwise
 * ({@code testDouble}: fixed answers and failures, optionally on a match).
 *
 * <p>The double serves every gateway under its own root, {@code /{gateway}} (lower case): point
 * the gateway at {@code http://<double>/{gateway}{basePath}} — the base URL's path, kept so the
 * operations' paths are the real ones.
 */
public final class TestDoubles {

    /** The token the double's OAuth2 endpoint hands out, and the one its operations then demand. */
    public static final String TOKEN = "double-token";

    private TestDoubles() {
    }

    /** The root the double serves the gateway under: {@code /salesforcecontact}. */
    public static String rootOf(GatewayEntity gateway) {
        return "/" + gateway.name().toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    /** What the gateway's base URL becomes against the double at {@code doubleUrl}. */
    public static String baseUrlAgainst(GatewayEntity gateway, String doubleUrl) {
        return doubleUrl + rootOf(gateway) + pathOf(gateway.baseUrl());
    }

    /** What the gateway's token URL becomes against the double at {@code doubleUrl}; null without OAuth2. */
    public static String tokenUrlAgainst(GatewayEntity gateway, String doubleUrl) {
        if (gateway.authType() != GatewayAuthType.OAuth2ClientCredentials) return null;
        return doubleUrl + rootOf(gateway) + tokenPath(gateway);
    }

    /** The WireMock mappings ({@code {"mappings": [...]}}) of the gateway's double. */
    public static Map<String, Object> mappings(GatewayEntity gateway, Function<String, ModelEntity> models) {
        var mappings = new ArrayList<Map<String, Object>>();
        var root = rootOf(gateway);
        var oauth = gateway.authType() == GatewayAuthType.OAuth2ClientCredentials;
        if (oauth) {
            mappings.add(ordered(
                    "request", ordered("method", "POST", "urlPath", root + tokenPath(gateway),
                            "bodyPatterns", List.of(Map.of("contains", "grant_type=client_credentials"))),
                    "response", ordered("status", 200, "headers", Map.of("Content-Type", "application/json"),
                            "jsonBody", ordered("access_token", TOKEN, "token_type", "Bearer", "expires_in", 3600))));
        }
        var behaviours = gateway.testDouble() == null ? List.<GatewayTestBehaviourEntity>of() : gateway.testDouble();
        var operations = gateway.operations() == null ? List.<GatewayOperationEntity>of() : gateway.operations();
        for (var op : operations) {
            var url = root + pathOf(gateway.baseUrl()) + op.path().replaceAll("\\{[^}]+}", "[^/]+");
            var declared = behaviours.stream().filter(b -> op.name().equals(b.operation())).toList();
            // declared answers first (priority 1, 2, …), in the order they were declared
            for (var i = 0; i < declared.size(); i++) {
                var b = declared.get(i);
                var request = request(gateway, op, url, b.whenPathContains(), oauth);
                if (b.whenQueryIs() != null && b.whenQueryIs().contains("=")) {
                    var nameValue = b.whenQueryIs().split("=", 2);
                    request.put("queryParameters", Map.of(nameValue[0].strip(), Map.of("equalTo", nameValue[1].strip())));
                }
                if (b.whenBodyContains() != null && !b.whenBodyContains().isBlank()) {
                    request.put("bodyPatterns", List.of(Map.of("contains", b.whenBodyContains())));
                }
                mappings.add(ordered("priority", i + 1, "request", request, "response", response(op, b.status(), b.body())));
            }
            // the default: a sample of what the operation answers
            var sample = op.outputModelId() == null ? null : sample(op.outputModelId(), models, 0);
            var response = new LinkedHashMap<String, Object>();
            response.put("status", defaultStatus(op));
            if (sample != null) {
                response.put("headers", Map.of("Content-Type", "application/json"));
                response.put("jsonBody", sample);
            }
            mappings.add(ordered("priority", 100, "request", request(gateway, op, url, null, oauth), "response", response));
        }
        return Map.of("mappings", mappings);
    }

    private static Map<String, Object> request(GatewayEntity gateway, GatewayOperationEntity op, String url,
                                               String pathContains, boolean oauth) {
        var request = new LinkedHashMap<String, Object>();
        request.put("method", op.httpMethod() == null ? "GET" : op.httpMethod().toUpperCase());
        // whenPathContains: the operation's path, and somewhere in it the text (a lookahead: with two
        // path parameters, only one of them carries it — /hotels/{hotel}/reservations/{id})
        request.put("urlPathPattern", pathContains == null || pathContains.isBlank() ? url
                : "(?=.*" + java.util.regex.Pattern.quote(pathContains) + ")" + url);
        var headers = new LinkedHashMap<String, Object>();
        // what the real one demands: the token its flow handed out, its API key
        if (oauth || gateway.authType() == GatewayAuthType.BearerToken) {
            headers.put("Authorization", oauth ? Map.of("equalTo", "Bearer " + TOKEN) : Map.of("matches", "Bearer .+"));
        } else if (gateway.authType() == GatewayAuthType.Basic) {
            headers.put("Authorization", Map.of("matches", "Basic .+"));
        }
        if (gateway.authApiKeyHeaderName() != null && !gateway.authApiKeyHeaderName().isBlank()
                && (gateway.authType() == GatewayAuthType.ApiKey || oauth)) {
            headers.put(gateway.authApiKeyHeaderName(), Map.of("matches", ".+"));
        }
        // the headers the spec makes required (x-hotelid): the real one refuses a call without them
        if (op.parameters() != null) {
            op.parameters().stream()
                    .filter(p -> "header".equalsIgnoreCase(p.location()) && p.required() && p.name() != null)
                    .forEach(p -> headers.putIfAbsent(p.name(), Map.of("matches", ".+")));
        }
        if (!headers.isEmpty()) request.put("headers", headers);
        return request;
    }

    private static Map<String, Object> response(GatewayOperationEntity op, Integer status, String body) {
        var response = new LinkedHashMap<String, Object>();
        response.put("status", status != null ? status : defaultStatus(op));
        if (body != null) {
            var trimmed = body.strip();
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                response.put("headers", Map.of("Content-Type", "application/json"));
            }
            response.put("body", body);
            if (body.contains("{{")) response.put("transformers", List.of("response-template"));
        }
        return response;
    }

    private static int defaultStatus(GatewayOperationEntity op) {
        return "POST".equalsIgnoreCase(op.httpMethod()) ? 201 : 200;
    }

    /** A sample instance of a model: a value per field, nested models two levels deep, lists of one. */
    static Object sample(String modelId, Function<String, ModelEntity> models, int depth) {
        var model = models.apply(modelId);
        if (model == null) return null;
        var sample = new LinkedHashMap<String, Object>();
        for (var field : model.fields() == null ? List.<ModelFieldEntity>of() : model.fields()) {
            var value = sampleOf(field, models, depth);
            if (value != null) sample.put(field.name(), value);
        }
        return sample;
    }

    private static Object sampleOf(ModelFieldEntity field, Function<String, ModelEntity> models, int depth) {
        if (field.modelId() != null && !field.modelId().isBlank()) {
            if (depth >= 2) return null;
            var nested = sample(field.modelId(), models, depth + 1);
            if (nested == null) return null;
            return field.type() != null && "array".equals(field.type().name()) ? List.of(nested) : nested;
        }
        var type = field.type() == null ? "string" : field.type().name();
        return switch (type) {
            case "integer" -> 1;
            case "number" -> 1.5;
            case "bool" -> true;
            case "date" -> "2027-01-01";
            case "dateTime" -> "2027-01-01T10:00:00Z";
            case "array" -> List.of();
            default -> field.name().toLowerCase().endsWith("id") ? field.name() + "-1" : field.name();
        };
    }

    private static String tokenPath(GatewayEntity gateway) {
        var path = pathOf(gateway.authOAuth2TokenUrl());
        return path.isEmpty() ? "/oauth/token" : path;
    }

    /** The path of a URL ({@code http://host:9083/rsv/v1} → {@code /rsv/v1}); a bare path as it is. */
    static String pathOf(String url) {
        if (url == null || url.isBlank()) return "";
        try {
            var path = url.contains("://") ? URI.create(url).getPath() : url;
            if (path == null) return "";
            return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static Map<String, Object> ordered(Object... keysAndValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keysAndValues.length; i += 2) map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return map;
    }
}
