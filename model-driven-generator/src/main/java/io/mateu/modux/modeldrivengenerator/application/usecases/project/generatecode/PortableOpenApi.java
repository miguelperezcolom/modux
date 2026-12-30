package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Describe only operations accepted by the portable planner, independently of the selected runtime. */
final class PortableOpenApi {
    private static final ObjectMapper JSON = new ObjectMapper();

    // OpenAPI patterns are searched, not anchored. Spell out Unicode White_Space because
    // JSON Schema validators disagree on the meaning of the regex whitespace shorthand.
    private static final String NON_BLANK = "[^\\u0009-\\u000D\\u0020\\u0085\\u00A0\\u1680"
            + "\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000]";

    static String render(PortableService plan) {
        var document = JSON.createObjectNode().put("openapi", "3.1.0");
        document.putObject("info").put("title", plan.slug()).put("version", "unreleased");
        var paths = document.putObject("paths");
        for (var operation : plan.operations()) {
            JsonNode op = JSON.valueToTree(operation);
            var post = paths.putObject(op.required("route").asText()).putObject("post");
            post.put("operationId", op.required("name").asText());
            var security = post.putArray("security");
            boolean secured = op.has("access");
            if (secured) {
                document.withObject("/components/securitySchemes").putObject("gateway")
                        .put("type", "http").put("scheme", "bearer").put("bearerFormat", "JWT");
                security.addObject().putArray("gateway");
                post.set("x-modux-access", op.required("access"));
            }
            body(post.putObject("requestBody").put("required", true), op.required("inputs"), true);
            var responses = post.putObject("responses");
            if (secured) {
                responses.putObject("401").put("description", "Authentication required");
                responses.putObject("403").put("description", "Permission denied");
            }
            body(responses.putObject("200").put("description", "Successful operation"), op.required("outputs"), false);
            responses.putObject("400").put("description", "Invalid request");
            if (op.has("durable")) {
                post.set("x-modux-durable", op.required("durable"));
                ((ObjectNode) responses.get("200")).put("description",
                        "Command receipt. Only accepted acknowledges a committed write. Check status before continuing.");
                post.at("/requestBody/content/application~1json/schema/properties").forEach(field -> {
                    if ("string".equals(field.path("type").asText()))
                        ((ObjectNode) field).putObject("not").put("pattern", "\\u0000");
                });
                var status = (ObjectNode) responses.at("/200/content/application~1json/schema/properties/status");
                status.putArray("enum").add("accepted").add("pending").add("conflict").add("invalid");
                responses.putObject("500").put("description", "Outcome unknown. Retry the identical command with the same commandId.");
            }
            if (op.required("custom").asBoolean()) {
                responses.putObject("500").put("description", "Invalid custom response");
                responses.putObject("501").put("description", "Custom implementation pending");
            }
            responses.forEach(response -> ((ObjectNode) response).putObject("headers")
                    .putObject("Cache-Control").put("required", true)
                    .putObject("schema").put("type", "string").put("const", "no-store"));
        }
        return document.toPrettyString();
    }

    private static void body(ObjectNode parent, JsonNode fields, boolean input) {
        var schema = parent.putObject("content").putObject("application/json").putObject("schema");
        schema.put("type", "object").put("additionalProperties", false);
        var required = schema.putArray("required");
        var properties = schema.putObject("properties");
        for (var field : fields) {
            var name = field.required("name").asText();
            if (field.required("required").asBoolean()) required.add(name);
            var property = properties.putObject(name);
            String classification = field.required("classification").asText();
            if (!"NONE".equals(classification)) property.put("x-modux-classification", classification);
            switch (field.required("type").asText()) {
                case "string" -> {
                    property.put("type", "string");
                    if (input) property.put("pattern", NON_BLANK);
                }
                case "bool" -> property.put("type", "boolean");
                case "integer" -> property.put("type", "integer").put("format", "int32")
                        .put("minimum", Integer.MIN_VALUE).put("maximum", Integer.MAX_VALUE);
                default -> throw new IllegalArgumentException("Unsupported portable field " + name);
            }
        }
    }
}
