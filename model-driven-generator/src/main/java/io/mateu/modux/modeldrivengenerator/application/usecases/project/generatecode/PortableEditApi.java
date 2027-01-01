package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/** Build a closed PATCH schema from the POST contract. Path slots alternate field names and ancestor IDs. */
final class PortableEditApi {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final List<String> KEYS = List.of("id", "commandId", "expectedVersion", "tenant");

    private PortableEditApi() {}

    static void describe(ObjectNode path) {
        var post = (ObjectNode) path.required("post");
        if (!post.at("/x-modux-durable/childEdits").asBoolean()) return;
        var patch = post.deepCopy();
        path.set("patch", patch);
        patch.put("operationId", post.required("operationId").asText() + "EditChildren");
        patch.put("description", "Apply ordered edits atomically by child ID. Each target may appear only once. "
                + "Retry the identical request with the same commandId. Only an accepted receipt acknowledges a write.");
        var schema = (ObjectNode) patch.at("/requestBody/content/application~1json/schema");
        var source = schema.required("properties");
        var fields = schema.putObject("properties");
        var required = schema.putArray("required");
        for (String key : KEYS) {
            if (!key.equals("tenant") || post.at("/x-modux-durable").has("tenancy")) {
                var property = (ObjectNode) source.required(key).deepCopy();
                if (key.equals("expectedVersion")) property.put("minimum", 1).put("maximum", 2147483645);
                fields.set(key, property);
                required.add(key);
            }
        }
        var changes = closed();
        changes.put("minProperties", 1);
        var editable = changes.putObject("properties");
        source.fields().forEachRemaining(entry -> {
            String name = entry.getKey();
            var value = entry.getValue();
            if (!KEYS.contains(name) && !value.has("properties") && !value.has("items"))
                editable.set(name, value);
        });
        if (!editable.isEmpty()) fields.set("changes", changes);
        required.add("edits");
        var edits = fields.putObject("edits").put("type", "array").put("minItems", 1).put("maxItems", 100);
        var alternatives = edits.putObject("items").putArray("oneOf");
        visit(source, JSON.arrayNode(), alternatives);
        if (alternatives.isEmpty()) throw new IllegalArgumentException("Expected an editable child collection");
    }

    private static void visit(JsonNode properties, ArrayNode path, ArrayNode alternatives) {
        properties.fields().forEachRemaining(entry -> {
            var field = entry.getValue();
            if (!field.has("properties") && !field.has("items")) return;
            var next = path.deepCopy();
            next.addObject().put("const", entry.getKey());
            if (field.has("properties")) {
                visit(field.required("properties"), next, alternatives);
                return;
            }
            var child = field.required("items").required("properties");
            var id = child.required("id");
            for (String verb : List.of("add", "update", "remove")) {
                var edit = closed();
                var required = edit.putArray("required").add("op").add("path").add("id");
                var fields = edit.putObject("properties");
                fields.putObject("op").put("const", verb);
                fields.putObject("path").put("type", "array").put("minItems", next.size())
                        .put("maxItems", next.size()).set("prefixItems", next.deepCopy());
                fields.set("id", id);
                if (!verb.equals("remove")) {
                    boolean add = verb.equals("add");
                    var values = closed();
                    var members = values.putObject("properties");
                    child.fields().forEachRemaining(member -> {
                        if (!member.getKey().equals("id") && (add || !hasArray(member.getValue())))
                            members.set(member.getKey(), member.getValue());
                    });
                    if (!add && members.isEmpty()) continue;
                    if (add && !members.isEmpty()) members.fieldNames().forEachRemaining(values.putArray("required")::add);
                    if (!add) values.put("minProperties", 1);
                    fields.set("values", values);
                    required.add("values");
                }
                alternatives.add(edit);
            }
            visit(child, next.add(id), alternatives);
        });
    }

    private static ObjectNode closed() {
        return JSON.objectNode().put("type", "object").put("additionalProperties", false);
    }

    private static boolean hasArray(JsonNode schema) {
        if (schema.has("items")) return true;
        for (var member : schema.path("properties")) if (hasArray(member)) return true;
        return false;
    }
}
