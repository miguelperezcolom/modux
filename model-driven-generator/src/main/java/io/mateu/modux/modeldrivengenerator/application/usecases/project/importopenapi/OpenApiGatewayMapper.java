package io.mateu.modux.modeldrivengenerator.application.usecases.project.importopenapi;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.gateway.vo.GatewayAuthType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayParameterEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityScheme;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure mapping from a parsed OpenAPI document to the Modux entities a gateway needs: typed models
 * (from {@code components.schemas}), gateway operations wired to their request/response models, and
 * the authentication type inferred from the security schemes. No persistence — the use case saves
 * the result.
 */
public final class OpenApiGatewayMapper {

    public record AuthInfo(GatewayAuthType type, String apiKeyHeaderName, String oauthTokenUrl, String oauthScopes) {}

    public record Result(List<ModelEntity> models, List<GatewayOperationEntity> operations, AuthInfo auth) {}

    private OpenApiGatewayMapper() {}

    public static Result map(OpenAPI openApi) {
        return map(openApi, null);
    }

    /**
     * Only the operations named in {@code only} — by operationId or as {@code METHOD /path} — and the
     * models they reach (their bodies, and what those nest, transitively). Big specs (a hotel PMS's
     * reservation API can be ~2 MB) carry hundreds of operations an integration does not use.
     * Null or empty: everything. A name that matches no operation is an error, never skipped silently.
     */
    public static Result map(OpenAPI openApi, java.util.Collection<String> only) {
        var models = buildModels(openApi);
        Map<String, String> nameToModelId = new LinkedHashMap<>();
        for (var m : models) {
            nameToModelId.put(m.name(), m.id());
        }
        // a body that is a named array answers with its element's model, as an inline array would
        arrayAliases(openApi).forEach((alias, item) -> {
            if (nameToModelId.containsKey(item)) nameToModelId.put(alias, nameToModelId.get(item));
        });
        var credentials = new java.util.LinkedHashSet<String>();
        var componentParameters = openApi.getComponents() == null || openApi.getComponents().getParameters() == null
                ? Map.<String, io.swagger.v3.oas.models.parameters.Parameter>of() : openApi.getComponents().getParameters();
        var operations = buildOperations(openApi.getPaths(), nameToModelId, componentParameters, credentials);
        var auth = inferAuth(openApi, credentials);
        if (only == null || only.isEmpty()) {
            return new Result(models, operations, auth);
        }
        var wanted = only.stream().map(String::strip).filter(w -> !w.isEmpty()).toList();
        var selected = operations.stream().filter(op -> wanted.stream().anyMatch(w -> matches(op, w))).toList();
        var unmatched = wanted.stream().filter(w -> operations.stream().noneMatch(op -> matches(op, w))).toList();
        if (!unmatched.isEmpty()) {
            throw new IllegalArgumentException("No operation in the spec is " + String.join(", ", unmatched)
                    + " (name one by operationId or as 'METHOD /path')");
        }
        var byId = new LinkedHashMap<String, ModelEntity>();
        models.forEach(m -> byId.put(m.id(), m));
        var reached = new java.util.LinkedHashSet<String>();
        for (var op : selected) {
            reach(op.inputModelId(), byId, reached);
            reach(op.outputModelId(), byId, reached);
        }
        return new Result(models.stream().filter(m -> reached.contains(m.id())).toList(), selected, auth);
    }

    private static boolean matches(GatewayOperationEntity op, String wanted) {
        if (wanted.equals(op.name())) return true;
        var space = wanted.indexOf(' ');
        return space > 0 && wanted.substring(0, space).equalsIgnoreCase(op.httpMethod())
                && wanted.substring(space + 1).strip().equals(op.path());
    }

    private static void reach(String modelId, Map<String, ModelEntity> byId, java.util.Set<String> reached) {
        if (modelId == null || !reached.add(modelId)) return;
        var model = byId.get(modelId);
        if (model == null || model.fields() == null) return;
        model.fields().forEach(f -> reach(f.modelId(), byId, reached));
    }

    // ─── Models from components.schemas ─────────────────────────────────────────

    private static List<ModelEntity> buildModels(OpenAPI openApi) {
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
            return List.of();
        }
        var schemas = openApi.getComponents().getSchemas();
        var aliases = arrayAliases(openApi);
        var scalars = scalarAliases(openApi);
        // pre-compute deterministic ids so $ref fields can point at the right model
        Map<String, String> nameToId = new LinkedHashMap<>();
        schemas.keySet().stream().filter(name -> !aliases.containsKey(name) && !scalars.containsKey(name))
                .forEach(name -> nameToId.put(name, modelId(name)));

        List<ModelEntity> models = new ArrayList<>();
        for (var entry : schemas.entrySet()) {
            var name = entry.getKey();
            if (aliases.containsKey(name)) continue; // not a model: a list of one (see arrayAliases)
            if (scalars.containsKey(name)) continue;  // not a model: a named string, number… (see scalarAliases)
            models.add(model(name, entry.getValue(), nameToId, aliases, scalars, models));
        }
        return models;
    }

    private static ModelEntity model(String name, Schema<?> schema, Map<String, String> nameToId,
                                     Map<String, String> aliases, Map<String, Schema<?>> scalars, List<ModelEntity> models) {
        List<ModelFieldEntity> fields = new ArrayList<>();
        var properties = schema.getProperties();
        if (properties != null) {
            for (var prop : properties.entrySet()) {
                var inline = inlineObject(prop.getValue());
                if (inline != null) {
                    // an object declared in place (a PMS spec: reservationProfiles: {type: object, properties: …}):
                    // a model of its own, named after where it is, so its fields are typed, not JSON text
                    var nested = uniqueName(name + pascalCase(prop.getKey()), nameToId);
                    nameToId.put(nested, modelId(nested));
                    models.add(model(nested, inline, nameToId, aliases, scalars, models));
                    var array = inline != unwrap(prop.getValue());
                    fields.add(new ModelFieldEntity(name + "-" + prop.getKey(), prop.getKey(), false,
                            array ? FieldDataType.array : FieldDataType.string, nameToId.get(nested), false, null, List.of()));
                    continue;
                }
                fields.add(field(name, prop.getKey(), prop.getValue(), nameToId, aliases, scalars));
            }
        }
        return new ModelEntity(nameToId.get(name), name, fields, List.of(), null);
    }

    /** The object schema declared in place by a property (or by the items of an array property); null if none. */
    private static Schema<?> inlineObject(Schema<?> property) {
        var schema = unwrap(property);
        if (schema.get$ref() != null) return null;
        if (schema.getProperties() != null && !schema.getProperties().isEmpty()) return schema;
        if ("array".equals(schema.getType()) && schema.getItems() != null) {
            var items = unwrap(schema.getItems());
            if (items.get$ref() == null && items.getProperties() != null && !items.getProperties().isEmpty()) return items;
        }
        return null;
    }

    private static String uniqueName(String name, Map<String, String> nameToId) {
        var candidate = name;
        for (int i = 2; nameToId.containsKey(candidate); i++) candidate = name + i;
        return candidate;
    }

    /**
     * Schemas that are only a list of another one ({@code reservationIdList: {type: array, items:
     * {$ref: uniqueID_Type}}}), by name → the element's name. They are not models: a field that
     * references one is a list of the element.
     */
    private static Map<String, String> arrayAliases(OpenAPI openApi) {
        var aliases = new LinkedHashMap<String, String>();
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) return aliases;
        openApi.getComponents().getSchemas().forEach((name, schema) -> {
            if ("array".equals(schema.getType()) && schema.getItems() != null) {
                var item = refName(unwrap(schema.getItems()).get$ref());
                if (item != null) aliases.put(name, item);
            }
        });
        return aliases;
    }

    /**
     * Schemas that are a plain value with a name — an enum ({@code profileTypeType: {type: string,
     * enum: [Guest, Company, …]}}), a constrained string, a number. They are not models (an empty
     * record cannot carry the value): a field that references one is a basic field of its type.
     */
    private static Map<String, Schema<?>> scalarAliases(OpenAPI openApi) {
        var scalars = new LinkedHashMap<String, Schema<?>>();
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) return scalars;
        openApi.getComponents().getSchemas().forEach((name, schema) -> {
            if (isScalar(schema)) scalars.put(name, schema);
        });
        return scalars;
    }

    private static boolean isScalar(Schema<?> schema) {
        if (schema == null || schema.get$ref() != null || schema.getAllOf() != null) return false;
        if (schema.getProperties() != null && !schema.getProperties().isEmpty()) return false;
        var type = schema.getType();
        if (type == null && schema.getTypes() != null && schema.getTypes().size() == 1) type = schema.getTypes().iterator().next();
        return type != null && java.util.Set.of("string", "integer", "number", "boolean").contains(type);
    }

    private static ModelFieldEntity field(String modelName, String fieldName, Schema<?> schema,
                                          Map<String, String> nameToId, Map<String, String> aliases,
                                          Map<String, Schema<?>> scalars) {
        schema = unwrap(schema);
        var refName = refName(schema.get$ref());
        if (refName != null && scalars.containsKey(refName)) {
            return new ModelFieldEntity(modelName + "-" + fieldName, fieldName, true,
                    dataType(scalars.get(refName)), null, false, null, List.of());
        }
        if (refName != null && aliases.containsKey(refName) && nameToId.containsKey(aliases.get(refName))) {
            return new ModelFieldEntity(modelName + "-" + fieldName, fieldName, false,
                    FieldDataType.array, nameToId.get(aliases.get(refName)), false, null, List.of());
        }
        // a list of another model: typed, so the DTO is a List of its record (not JSON text)
        if (refName == null && "array".equals(schema.getType()) && schema.getItems() != null) {
            var itemRef = refName(unwrap(schema.getItems()).get$ref());
            if (itemRef != null && aliases.containsKey(itemRef)) itemRef = null; // a list of lists: JSON text
            if (itemRef != null && nameToId.containsKey(itemRef)) {
                return new ModelFieldEntity(modelName + "-" + fieldName, fieldName, false,
                        FieldDataType.array, nameToId.get(itemRef), false, null, List.of());
            }
        }
        if (refName != null && nameToId.containsKey(refName)) {
            // reference to another model
            return new ModelFieldEntity(modelName + "-" + fieldName, fieldName, false,
                    FieldDataType.string, nameToId.get(refName), false, null, List.of());
        }
        return new ModelFieldEntity(modelName + "-" + fieldName, fieldName, true,
                dataType(schema), null, false, null, List.of());
    }

    private static FieldDataType dataType(Schema<?> schema) {
        var type = schema.getType();
        var format = schema.getFormat();
        if (type == null) {
            return FieldDataType.string;
        }
        return switch (type) {
            case "integer" -> FieldDataType.integer;
            case "number" -> FieldDataType.number;
            case "boolean" -> FieldDataType.bool;
            case "array" -> FieldDataType.array;
            case "string" -> switch (format == null ? "" : format) {
                case "date" -> FieldDataType.date;
                case "date-time" -> FieldDataType.dateTime;
                case "binary", "byte" -> FieldDataType.file;
                default -> FieldDataType.string;
            };
            default -> FieldDataType.string;
        };
    }

    // ─── Operations wired to their request/response models ──────────────────────

    private static List<GatewayOperationEntity> buildOperations(io.swagger.v3.oas.models.Paths paths,
                                                                Map<String, String> nameToModelId,
                                                                Map<String, io.swagger.v3.oas.models.parameters.Parameter> componentParameters,
                                                                java.util.Set<String> credentials) {
        if (paths == null) {
            return List.of();
        }
        List<GatewayOperationEntity> ops = new ArrayList<>();
        for (var pathEntry : paths.entrySet()) {
            var path = pathEntry.getKey();
            PathItem item = pathEntry.getValue();
            addOp(ops, "GET", path, item.getGet(), nameToModelId, componentParameters, credentials);
            addOp(ops, "POST", path, item.getPost(), nameToModelId, componentParameters, credentials);
            addOp(ops, "PUT", path, item.getPut(), nameToModelId, componentParameters, credentials);
            addOp(ops, "PATCH", path, item.getPatch(), nameToModelId, componentParameters, credentials);
            addOp(ops, "DELETE", path, item.getDelete(), nameToModelId, componentParameters, credentials);
            addOp(ops, "HEAD", path, item.getHead(), nameToModelId, componentParameters, credentials);
            addOp(ops, "OPTIONS", path, item.getOptions(), nameToModelId, componentParameters, credentials);
            addOp(ops, "TRACE", path, item.getTrace(), nameToModelId, componentParameters, credentials);
        }
        return ops;
    }

    private static void addOp(List<GatewayOperationEntity> ops, String method, String path,
                              Operation operation, Map<String, String> nameToModelId,
                              Map<String, io.swagger.v3.oas.models.parameters.Parameter> componentParameters,
                              java.util.Set<String> credentials) {
        if (operation == null) {
            return;
        }
        var name = (operation.getOperationId() != null && !operation.getOperationId().isBlank())
                ? operation.getOperationId() : method + " " + path;
        var inputModelId = requestModelId(operation, nameToModelId);
        var outputModelId = responseModelId(operation, nameToModelId);
        ops.add(new GatewayOperationEntity(
                UUID.randomUUID().toString(), name, method, path,
                inputModelId, outputModelId, null, null, null, false, null, null,
                buildParameters(operation, componentParameters, credentials)));
    }

    /**
     * The operation's arguments. A shared parameter ({@code $ref}) is resolved. Credentials are not
     * arguments — the {@code Authorization} header and an application/API key header are the gateway's
     * auth, read from configuration — and are collected in {@code credentials} instead; an optional
     * header shared by the whole API (a {@code $ref}: a trace id, a locale) is left out.
     */
    private static List<GatewayParameterEntity> buildParameters(Operation operation,
                                                                Map<String, io.swagger.v3.oas.models.parameters.Parameter> componentParameters,
                                                                java.util.Set<String> credentials) {
        if (operation.getParameters() == null) {
            return List.of();
        }
        List<GatewayParameterEntity> params = new ArrayList<>();
        for (var declared : operation.getParameters()) {
            var p = declared.get$ref() != null ? componentParameters.get(refName(declared.get$ref())) : declared;
            if (p == null || p.getName() == null) {
                continue;
            }
            var in = p.getIn();
            if ("header".equals(in)) {
                if (isCredentialHeader(p.getName())) {
                    credentials.add(p.getName());
                    continue;
                }
                var shared = declared.get$ref() != null || componentParameters.values().stream()
                        .anyMatch(c -> p.getName().equals(c.getName()) && "header".equals(c.getIn()));
                if (shared && !Boolean.TRUE.equals(p.getRequired())) {
                    continue;
                }
            }
            if (!"path".equals(in) && !"query".equals(in) && !"header".equals(in) && !"cookie".equals(in)) {
                continue;
            }
            var type = p.getSchema() != null ? dataType(p.getSchema()).name() : "string";
            params.add(new GatewayParameterEntity(
                    p.getName(), in, type, Boolean.TRUE.equals(p.getRequired())));
        }
        return params;
    }

    private static String requestModelId(Operation operation, Map<String, String> nameToModelId) {
        if (operation.getRequestBody() == null || operation.getRequestBody().getContent() == null) {
            return null;
        }
        return schemaModelId(jsonSchema(operation.getRequestBody().getContent()), nameToModelId);
    }

    private static String responseModelId(Operation operation, Map<String, String> nameToModelId) {
        if (operation.getResponses() == null) {
            return null;
        }
        // `default` is the answer for every code not declared — usually the error. It is the output
        // only when the operation declares no success code at all (a 201 without a body is not a
        // reason to type the operation with its error schema).
        boolean declaresSuccess = operation.getResponses().keySet().stream().anyMatch(c -> c.startsWith("2"));
        var codes = declaresSuccess ? List.of("200", "201", "202") : List.of("default");
        for (var code : codes) {
            var response = operation.getResponses().get(code);
            if (response != null && response.getContent() != null) {
                var id = schemaModelId(jsonSchema(response.getContent()), nameToModelId);
                if (id != null) {
                    return id;
                }
            }
        }
        return null;
    }

    private static Schema<?> jsonSchema(io.swagger.v3.oas.models.media.Content content) {
        if (content == null) {
            return null;
        }
        // a JSON media type that has a schema (application/json may be listed empty next to
        // application/json;charset=UTF-8), else any that has one
        var media = content.entrySet().stream()
                .filter(e -> e.getKey().contains("json") && e.getValue() != null && e.getValue().getSchema() != null)
                .map(Map.Entry::getValue).findFirst()
                .or(() -> content.values().stream().filter(m -> m != null && m.getSchema() != null).findFirst())
                .orElse(null);
        return media != null ? unwrap(media.getSchema()) : null;
    }

    /** Resolves a schema (direct $ref or array-of-$ref) to the id of the model it represents. */
    private static String schemaModelId(Schema<?> schema, Map<String, String> nameToModelId) {
        if (schema == null) {
            return null;
        }
        var ref = refName(schema.get$ref());
        if (ref != null) {
            return nameToModelId.get(ref);
        }
        if ("array".equals(schema.getType()) && schema.getItems() != null) {
            var itemRef = refName(schema.getItems().get$ref());
            if (itemRef != null) {
                return nameToModelId.get(itemRef);
            }
        }
        return null;
    }

    // ─── Auth from security schemes ─────────────────────────────────────────────

    private static boolean isCredentialHeader(String name) {
        return name.equalsIgnoreCase("authorization") || name.toLowerCase().matches(".*\\b(app|api)[-_]?key\\b.*");
    }

    /**
     * From the security schemes; a spec that declares none (some vendors' published specs) still shows its
     * credentials as headers: an {@code Authorization} header means a token, a key header is sent too.
     */
    private static AuthInfo inferAuth(OpenAPI openApi, java.util.Set<String> credentialHeaders) {
        if (openApi.getComponents() == null || openApi.getComponents().getSecuritySchemes() == null
                || openApi.getComponents().getSecuritySchemes().isEmpty()) {
            var keyHeader = credentialHeaders.stream().filter(h -> !h.equalsIgnoreCase("authorization")).findFirst().orElse(null);
            var token = credentialHeaders.stream().anyMatch(h -> h.equalsIgnoreCase("authorization"));
            return token ? new AuthInfo(GatewayAuthType.BearerToken, keyHeader, null, null)
                    : keyHeader != null ? new AuthInfo(GatewayAuthType.ApiKey, keyHeader, null, null)
                    : new AuthInfo(GatewayAuthType.None, null, null, null);
        }
        SecurityScheme scheme = openApi.getComponents().getSecuritySchemes().values().iterator().next();
        if (scheme.getType() == null) {
            return new AuthInfo(GatewayAuthType.None, null, null, null);
        }
        return switch (scheme.getType()) {
            case APIKEY -> new AuthInfo(GatewayAuthType.ApiKey, scheme.getName(), null, null);
            case HTTP -> "basic".equalsIgnoreCase(scheme.getScheme())
                    ? new AuthInfo(GatewayAuthType.Basic, null, null, null)
                    : new AuthInfo(GatewayAuthType.BearerToken, null, null, null);
            case OAUTH2 -> {
                String tokenUrl = null;
                String scopes = null;
                if (scheme.getFlows() != null && scheme.getFlows().getClientCredentials() != null) {
                    var flow = scheme.getFlows().getClientCredentials();
                    tokenUrl = flow.getTokenUrl();
                    if (flow.getScopes() != null) {
                        scopes = String.join(",", flow.getScopes().keySet());
                    }
                }
                yield new AuthInfo(GatewayAuthType.OAuth2ClientCredentials, null, tokenUrl, scopes);
            }
            default -> new AuthInfo(GatewayAuthType.None, null, null, null);
        };
    }

    // ─── helpers ────────────────────────────────────────────────────────────────

    static String modelId(String schemaName) {
        return "model-oapi-" + kebab(schemaName);
    }

    /** Turns an OpenAPI title into a valid PascalCase identifier for the gateway name/class. */
    public static String pascalCase(String s) {
        if (s == null || s.isBlank()) {
            return s;
        }
        var sb = new StringBuilder();
        boolean up = true;
        for (char c : s.toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                sb.append(up ? Character.toUpperCase(c) : c);
                up = false;
            } else {
                up = true;
            }
        }
        return sb.isEmpty() ? s : sb.toString();
    }

    /**
     * {@code allOf: [{$ref: X}, {example: …}]} is X: specs wrap a reference to attach an example or a
     * description. Anything that adds properties is a real composition and stays as it is.
     */
    private static Schema<?> unwrap(Schema<?> schema) {
        if (schema == null || schema.get$ref() != null || schema.getAllOf() == null) {
            return schema;
        }
        Schema<?> ref = null;
        for (var member : schema.getAllOf()) {
            Schema<?> m = (Schema<?>) member;
            if (m.get$ref() != null) {
                if (ref != null) return schema;
                ref = m;
            } else if (m.getProperties() != null && !m.getProperties().isEmpty() || m.getAllOf() != null) {
                return schema;
            }
        }
        return ref != null ? ref : schema;
    }

    private static String refName(String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        return ref.substring(ref.lastIndexOf('/') + 1);
    }

    static String kebab(String s) {
        if (s == null || s.isBlank()) {
            return s;
        }
        var sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) {
                    sb.append('-');
                }
                sb.append(Character.toLowerCase(c));
            } else if (Character.isLetterOrDigit(c)) {
                sb.append(c);
            } else {
                sb.append('-');
            }
        }
        return sb.toString();
    }
}
