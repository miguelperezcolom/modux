package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.gateway.vo.GatewayAuthType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayParameterEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * What this system expects of an external one, as a Pact file (specification 3) to hand to whoever
 * owns it: each operation of the gateway, the call as the adapter makes it and what it reads from
 * the answer. Values are examples; the types are what has to hold.
 */
public final class PactFiles {

    private PactFiles() {
    }

    public static Map<String, Object> pact(String consumer, String provider, GatewayEntity gateway, Function<String, ModelEntity> models) {
        var interactions = new ArrayList<Object>();
        for (var op : gateway.operations() == null ? List.<GatewayOperationEntity>of() : gateway.operations()) {
            interactions.add(interaction(gateway, op, models));
        }
        var pact = new LinkedHashMap<String, Object>();
        pact.put("consumer", Map.of("name", consumer));
        pact.put("provider", Map.of("name", provider));
        pact.put("interactions", interactions);
        pact.put("metadata", Map.of("pactSpecification", Map.of("version", "3.0.0")));
        return pact;
    }

    private static Map<String, Object> interaction(GatewayEntity gateway, GatewayOperationEntity op, Function<String, ModelEntity> models) {
        var method = op.httpMethod() == null ? "GET" : op.httpMethod().toUpperCase();
        var request = new LinkedHashMap<String, Object>();
        var rules = new LinkedHashMap<String, Object>();
        request.put("method", method);
        var path = TestDoubles.pathOf(gateway.baseUrl()) + op.path();
        request.put("path", path.replaceAll("\\{([^}]+)}", "$1-1"));
        if (path.contains("{")) rules.put("path", matching(Map.of("match", "regex", "regex", pathRegex(path))));

        var query = new LinkedHashMap<String, Object>();
        var queryRules = new LinkedHashMap<String, Object>();
        var headers = new LinkedHashMap<String, Object>();
        var headerRules = new LinkedHashMap<String, Object>();
        for (var p : op.parameters() == null ? List.<GatewayParameterEntity>of() : op.parameters()) {
            if (!p.required() || p.name() == null) continue;
            if ("query".equalsIgnoreCase(p.location())) {
                query.put(p.name(), List.of(example(p)));
                queryRules.put(p.name(), matching(Map.of("match", "type")));
            } else if ("header".equalsIgnoreCase(p.location())) {
                headers.put(p.name(), example(p));
                headerRules.put(p.name(), matching(Map.of("match", "regex", "regex", ".+")));
            }
        }
        // never a credential: an example, and the shape the real one has
        var auth = gateway.authType();
        if (auth == GatewayAuthType.BearerToken || auth == GatewayAuthType.OAuth2ClientCredentials || auth == GatewayAuthType.Basic) {
            var scheme = auth == GatewayAuthType.Basic ? "Basic" : "Bearer";
            headers.put("Authorization", scheme + " example");
            headerRules.put("Authorization", matching(Map.of("match", "regex", "regex", scheme + " .+")));
        }
        if (gateway.authApiKeyHeaderName() != null && !gateway.authApiKeyHeaderName().isBlank()
                && (auth == GatewayAuthType.ApiKey || auth == GatewayAuthType.OAuth2ClientCredentials)) {
            headers.put(gateway.authApiKeyHeaderName(), "example");
            headerRules.put(gateway.authApiKeyHeaderName(), matching(Map.of("match", "regex", "regex", ".+")));
        }
        var body = op.inputModelId() == null || method.equals("GET") || method.equals("DELETE") ? null : TestDoubles.sample(op.inputModelId(), models, 0);
        if (body != null) {
            headers.put("Content-Type", "application/json");
            headerRules.put("Content-Type", matching(Map.of("match", "regex", "regex", "application/json.*")));
            rules.put("body", Map.of("$", matching(Map.of("match", "type"))));
        }
        if (!query.isEmpty()) {
            request.put("query", query);
            rules.put("query", queryRules);
        }
        if (!headers.isEmpty()) {
            request.put("headers", headers);
            rules.put("header", headerRules);
        }
        if (body != null) request.put("body", body);
        if (!rules.isEmpty()) request.put("matchingRules", rules);

        var response = new LinkedHashMap<String, Object>();
        response.put("status", TestDoubles.defaultStatus(op));
        var answer = op.outputModelId() == null ? null : TestDoubles.sample(op.outputModelId(), models, 0);
        if (answer != null) {
            response.put("headers", Map.of("Content-Type", "application/json"));
            response.put("body", answer);
            response.put("matchingRules", Map.of(
                    "header", Map.of("Content-Type", matching(Map.of("match", "regex", "regex", "application/(.+\\+)?json.*"))),
                    "body", Map.of("$", matching(Map.of("match", "type")))));
        }
        var interaction = new LinkedHashMap<String, Object>();
        interaction.put("description", op.name());
        // what has to exist on the other side for the call to be answered: its owner prepares it
        interaction.put("providerStates", List.of(Map.of("name", op.name() + " can be answered")));
        interaction.put("request", request);
        interaction.put("response", response);
        return interaction;
    }

    private static String pathRegex(String path) {
        var regex = new StringBuilder("^");
        var parameter = Pattern.compile("\\{[^}]+}").matcher(path);
        var from = 0;
        while (parameter.find()) {
            regex.append(literal(path.substring(from, parameter.start()))).append("[^/]+");
            from = parameter.end();
        }
        return regex.append(literal(path.substring(from))).append('$').toString();
    }

    /** Escaped one by one: Pact has readers in many languages, and \Q…\E is Java's own. */
    private static String literal(String s) {
        return s.replaceAll("([.\\\\+*?\\[\\]^$(){}|])", "\\\\$1");
    }

    private static String example(GatewayParameterEntity p) {
        return switch (p.type() == null ? "string" : p.type()) {
            case "integer", "number" -> "1";
            case "boolean", "bool" -> "true";
            case "date" -> "2027-01-01";
            default -> p.name() + "-1";
        };
    }

    private static Map<String, Object> matching(Map<String, Object> matcher) {
        return Map.of("combine", "AND", "matchers", List.of(matcher));
    }
}
