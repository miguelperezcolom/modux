package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * What a system offers and exchanges, as the model says it: the APIs of its services (use cases
 * exposed over REST) and its events (who publishes each, on which topic, who consumes it). Two
 * projections of the same inventory: an <b>AsyncAPI</b> document per service, and the
 * <b>catalogue</b> of the whole system (Markdown for people, JSON for tools).
 */
public final class EventCatalog {

    /**
     * Something a service answers over REST: a use case it exposes, or an operation of an API of the
     * model ({@code useCase} is then the operation's name, and {@code served} says how it answers).
     */
    public record Api(String service, String useCase, String title, String method, String path, String version,
                      String inputModelId, String outputModelId, List<String> roles,
                      @com.fasterxml.jackson.annotation.JsonIgnore boolean signedIn,
                      @com.fasterxml.jackson.annotation.JsonIgnore Served served) {
        /** Without the sign-in requirement: an operation with roles needs a signed-in caller, one without is public. */
        public Api(String service, String useCase, String title, String method, String path, String version,
                   String inputModelId, String outputModelId, List<String> roles) {
            this(service, useCase, title, method, path, version, inputModelId, outputModelId, roles,
                    roles != null && !roles.isEmpty(), null);
        }

        public Api(String service, String useCase, String title, String method, String path, String version,
                   String inputModelId, String outputModelId, List<String> roles, Served served) {
            this(service, useCase, title, method, path, version, inputModelId, outputModelId, roles,
                    roles != null && !roles.isEmpty(), served);
        }

        /** Whether a signed-in caller is needed, as the generated security says (no answering API behind it). */
        public Api(String service, String useCase, String title, String method, String path, String version,
                   String inputModelId, String outputModelId, List<String> roles, boolean signedIn) {
            this(service, useCase, title, method, path, version, inputModelId, outputModelId, roles, signedIn, null);
        }
    }

    /**
     * How an operation of an API answers.
     *
     * @param api    the name of the API
     * @param kind   {@code useCase}, {@code create}, {@code update} or {@code delete}, which run a use case;
     *               {@code Single}, {@code List} or {@code Page}, which answer a query
     * @param schema the name of what it takes or gives: the use case, or the row of the query
     * @param row    the JSON schema of that row
     * @param sunset when it stops being served; empty when nobody said
     */
    public record Served(String api, String kind, String schema, Map<String, Object> row, String sunset) {
        boolean query() {
            return List.of("Single", "List", "Page").contains(kind);
        }
    }

    /** An event a service publishes on a topic. */
    public record Published(String service, String event, String topic, String modelId, String description) {}

    /** Something that consumes a topic: a service's subscription, or a workflow it starts. */
    public record Consumed(String consumer, String kind, String name, String topic, String event, String modelId) {}

    /** An address a service answers at, as the model declares it (a URL and its environment). */
    public record Server(String url, String environment, String description) {}

    /** What the contracts of a service say besides its operations: who owns it and where it answers. */
    public record ServiceContract(String owner, List<Server> servers) {}

    /**
     * What the generated contracts need beyond the inventory: each service's owner and addresses, the
     * description of each use case (by {@code service/useCase}), how a caller with a role authenticates
     * ({@link #BEARER} with an identity provider in the model, {@link #BASIC} for the local development
     * login otherwise), whether the system has a broker (for the AsyncAPI {@code servers}), and what is
     * on its way out: {@code service/useCase}, {@code api:name version} and {@code event:name}, and by
     * the same names the day it is withdrawn, when somebody said it.
     */
    public record Contracts(Map<String, ServiceContract> services, Map<String, String> descriptions,
                            String authentication, boolean kafka, Set<String> deprecated, Map<String, String> sunsets) {
        public Contracts(Map<String, ServiceContract> services, Map<String, String> descriptions, String authentication, boolean kafka,
                         Set<String> deprecated) {
            this(services, descriptions, authentication, kafka, deprecated, Map.of());
        }

        /** The first day any of them is withdrawn; null when nobody said. */
        public String sunsetOf(List<String> keys) {
            return keys.stream().map(sunsets::get).filter(java.util.Objects::nonNull).sorted().findFirst().orElse(null);
        }

        /** Nothing, or what a reader has to know of something on its way out. */
        String told(List<String> keys) {
            var date = sunsetOf(keys);
            return date != null ? "until " + date : keys.stream().anyMatch(deprecated::contains) ? "deprecated" : "";
        }

        /** Nothing in it is on its way out. */
        public Contracts(Map<String, ServiceContract> services, Map<String, String> descriptions, String authentication, boolean kafka) {
            this(services, descriptions, authentication, kafka, Set.of());
        }

        public static final String BEARER = "bearer";
        public static final String BASIC = "basic";
        public static final Contracts NONE = new Contracts(Map.of(), Map.of(), BASIC, true);
    }

    public record Inventory(String project, List<Api> apis, List<Published> published, List<Consumed> consumed,
                            Contracts contracts) {
        public Inventory(String project, List<Api> apis, List<Published> published, List<Consumed> consumed) {
            this(project, apis, published, consumed, Contracts.NONE);
        }

        public Contracts contracts() {
            return contracts == null ? Contracts.NONE : contracts;
        }
    }

    /** The names an operation goes by among what is on its way out: its use case's, or its API's. */
    static List<String> keysOf(Api api) {
        return api.served() == null ? List.of(api.service() + "/" + api.useCase())
                : List.of(api.service() + "/" + api.useCase(), "api:" + api.served().api() + " " + api.version());
    }

    /** The version of an operation and, on its way out, until when. */
    static String versionOf(Inventory inventory, Api api) {
        var told = inventory.contracts().told(keysOf(api));
        var version = api.version() == null ? "" : api.version();
        return told.isEmpty() ? version : version.isEmpty() ? told : version + ", " + told;
    }

    /** A date as the Sunset header says it (RFC 8594). */
    public static String httpDate(String date) {
        return java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(java.time.LocalDate.parse(date).atStartOfDay(java.time.ZoneOffset.UTC));
    }

    private EventCatalog() {
    }

    /** The AsyncAPI 2.6 document of one service: what it sends ({@code subscribe}) and receives ({@code publish}). */
    public static Map<String, Object> asyncApi(Inventory inventory, String service, Function<String, ModelEntity> models) {
        return asyncApi(inventory, service, models, Map.of());
    }

    public record WireEvent(String topic, String name) {}

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asyncApi(Inventory inventory, String service, Function<String, ModelEntity> models,
                                                Map<WireEvent, Map<String, Object>> avro) {
        var contract = inventory.contracts().services().get(service);
        var doc = new LinkedHashMap<String, Object>();
        doc.put("asyncapi", "2.6.0");
        doc.put("info", info(service + " — events", "Generated by modux from the model of " + inventory.project()
                + ". subscribe: what " + service + " publishes; publish: what it consumes.", contract));
        if (inventory.contracts().kafka()) {
            // the broker of the generated docker-compose; each environment's own is deployment configuration
            doc.put("servers", Map.of("development", ordered("url", "kafka:9092", "protocol", "kafka",
                    "description", "Development: the Kafka broker of the generated docker-compose (kafka:9092 inside"
                            + " its network, localhost:29092 from the host).")));
        }
        doc.put("tags", List.of(ordered("name", service, "description", "Events of the " + service + " service.")));
        var channels = new java.util.TreeMap<String, Object>();
        var schemas = new java.util.TreeMap<String, Object>();
        var messages = new java.util.TreeMap<String, Object>();
        for (var p : inventory.published()) {
            if (!service.equals(p.service())) continue;
            var channel = (Map<String, Object>) channels.computeIfAbsent(p.topic(), t -> new LinkedHashMap<String, Object>());
            // AsyncAPI 2.6 has no field for it
            var description = (!inventory.contracts().deprecated().contains("event:" + p.event()) ? ""
                    : inventory.contracts().sunsets().get("event:" + p.event()) instanceof String date ? "Deprecated: published until " + date + ". "
                    : "Deprecated: on its way out. ")
                    + service + " publishes " + p.event() + " on " + p.topic() + "."
                    + (p.description() != null && !p.description().isBlank() ? " " + p.description().trim() : "");
            channel.put("subscribe", ordered("operationId", lowerFirst(p.event()), "description", description,
                    "tags", List.of(Map.of("name", service)),
                    "message", Map.of("$ref", "#/components/messages/" + p.event())));
            if (!messages.containsKey(p.event())) messages.put(p.event(), message(p.event(), p.modelId(), p.description(), models, schemas,
                    avro.get(new WireEvent(p.topic(), p.event())), p.topic()));
        }
        for (var c : inventory.consumed()) {
            if (!service.equals(c.consumer())) continue;
            var channel = (Map<String, Object>) channels.computeIfAbsent(c.topic(), t -> new LinkedHashMap<String, Object>());
            var name = c.event() != null ? c.event() : c.name();
            // a projection listens to several events, and somebody else may listen to this one
            var several = List.of("projection", "aggregation", "notification").contains(c.kind());
            if (several && channel.containsKey("publish")) continue;
            channel.put("publish", ordered("operationId", lowerFirst(several ? typeName(c.name()) + "On" + typeName(name) : c.name()),
                    "description", service + " consumes " + name + " from " + c.topic() + " (" + c.kind() + " " + c.name() + ").",
                    "tags", List.of(Map.of("name", service)),
                    "message", Map.of("$ref", "#/components/messages/" + name)));
            // only a message it keeps registers its schemas: a discarded one would leave them unused
            if (!messages.containsKey(name)) messages.put(name, message(name, c.modelId(), null, models, schemas,
                    avro.get(new WireEvent(c.topic(), name)), c.topic()));
        }
        doc.put("channels", channels);
        doc.put("components", ordered("messages", messages, "schemas", schemas));
        return doc;
    }

    /**
     * The OpenAPI 3.0 document of one service's REST use cases, as the generated controllers serve them
     * ({@code usecase-rest-controller.ftl}): one operation per use case, its {@code <UseCase>Command} as the
     * JSON body (with the model's validations as JSON Schema keywords, since the command enforces them with
     * {@code @Valid}) and its {@code <UseCase>Result} as the answer; the errors it can answer (a problem
     * document); and, for a use case with roles, the scheme a caller authenticates with. A use case
     * without roles is public by the model's decision, and says so with an empty {@code security}.
     */
    public static Map<String, Object> openApi(Inventory inventory, String service, Function<String, ModelEntity> models) {
        return openApi(inventory, service, models, field -> false);
    }

    /** The same, knowing which fields hold a whole model ({@code holds}) instead of a reference to it. */
    public static Map<String, Object> openApi(Inventory inventory, String service, Function<String, ModelEntity> models,
                                              java.util.function.Predicate<ModelFieldEntity> holds) {
        var contracts = inventory.contracts();
        var contract = contracts.services().get(service);
        var doc = new LinkedHashMap<String, Object>();
        doc.put("openapi", "3.0.3");
        doc.put("info", info(service + " — API", "Generated by modux from the model of " + inventory.project() + ".", contract));
        var servers = servers(contract);
        if (!servers.isEmpty()) doc.put("servers", servers);
        doc.put("tags", List.of(ordered("name", service, "description", "Use cases of the " + service + " service.")));
        var paths = new java.util.TreeMap<String, Object>();
        var schemas = new java.util.TreeMap<String, Object>();
        var secured = false;
        var scheme = Contracts.BEARER.equals(contracts.authentication()) ? "bearerAuth" : "basicAuth";
        var operationIds = new java.util.HashSet<String>();
        for (var api : inventory.apis()) {
            if (!service.equals(api.service())) continue;
            var served = api.served();
            var className = served == null ? typeName(api.useCase()) : served.schema();
            var operation = new LinkedHashMap<String, Object>();
            var operationId = lowerFirst(api.useCase());
            // an API may call an operation what a use case is called, or what another version calls it
            if (!operationIds.add(operationId)) {
                operationId = lowerFirst(typeName(served == null ? api.version() + "-" + api.useCase() : served.api() + "-" + api.version() + "-" + api.useCase()));
                for (int i = 2; !operationIds.add(operationId); i++) operationId = operationId.replaceAll("_\\d+$", "") + "_" + i;
            }
            operation.put("operationId", operationId);
            if (api.title() != null && !api.title().isBlank()) operation.put("summary", api.title());
            var description = contracts.descriptions().get(api.service() + "/" + api.useCase());
            operation.put("description", description != null && !description.isBlank() ? description.trim()
                    : served == null ? "Runs the " + api.useCase() + " use case of " + service + "."
                    : api.useCase() + ", of the " + served.api() + " API.");
            var sunset = served != null && served.sunset() != null && !served.sunset().isBlank() ? served.sunset()
                    : contracts.sunsetOf(keysOf(api)) instanceof String date ? httpDate(date) : "";
            if (!sunset.isEmpty() || keysOf(api).stream().anyMatch(contracts.deprecated()::contains)) operation.put("deprecated", true);
            operation.put("tags", List.of(service));
            var input = api.inputModelId() == null ? null : models.apply(api.inputModelId());
            var takesBody = served == null || !served.query() && !served.kind().equals("delete") && !List.of("GET", "DELETE").contains(api.method());
            // another operation with a body may have the same command
            var kept = schemas.containsKey(className + "Command");
            if (served == null || !served.query()) {
                schemas.put(className + "Command", record(input, true, "id", ordered("type", "integer", "format", "int64",
                    "minimum", Long.MIN_VALUE, "maximum", Long.MAX_VALUE), holds, models, schemas));
            }
            var parameters = parameters(api, input == null ? null : (Map<?, ?>) schemas.get(className + "Command"));
            if (!parameters.isEmpty()) operation.put("parameters", parameters);
            // without a body, what is asked comes in the address
            if (takesBody) operation.put("requestBody", ordered("required", true, "content",
                    Map.of("application/json", Map.of("schema", Map.of("$ref", "#/components/schemas/" + className + "Command")))));
            else if (!kept) schemas.remove(className + "Command");
            var output = api.outputModelId() == null ? null : models.apply(api.outputModelId());
            var responses = new LinkedHashMap<String, Object>();
            var ok = new LinkedHashMap<String, Object>();
            ok.put("description", "OK");
            if (served != null && served.query()) {
                schemas.put(className, served.row());
                ok.put("content", Map.of("application/json", Map.of("schema", answer(served))));
            } else if (served != null && served.kind().equals("create")) {
                ok.put("description", "Its id.");
                ok.put("content", Map.of("text/plain", Map.of("schema", ordered("type", "string", "maxLength", 255))));
            } else if (output != null) {
                schemas.put(className + "Result", record(output, false, null, null, holds, models, schemas));
                ok.put("content", Map.of("application/json",
                        Map.of("schema", Map.of("$ref", "#/components/schemas/" + className + "Result"))));
            }
            if (!sunset.isEmpty()) ok.put("headers", Map.of("Sunset",
                    ordered("description", "When it stops being served: " + sunset + ".", "schema", ordered("type", "string", "maxLength", 64))));
            responses.put("200", ok);
            if (served != null && served.kind().equals("Single")) responses.put("404", error("There is none."));
            responses.put("400", error("The request is malformed, or breaks the model's validations or a business rule."));
            var roles = api.roles() == null ? List.<String>of() : api.roles();
            // a signed-in caller is needed when the use case lists roles, and in a system with a login
            // unless the model declares it public (publicAccess)
            var signedIn = api.signedIn() || !roles.isEmpty();
            if (signedIn) {
                secured = true;
                responses.put("401", error("Authentication is required, or failed."));
            }
            if (!roles.isEmpty()) {
                responses.put("403", error("The caller is not allowed to run it."));
            }
            responses.put("500", error("An unexpected error."));
            operation.put("responses", responses);
            // public: [{}], the OpenAPI way to say «no credentials needed» (an empty list would be
            // dropped by the YAML writer, which leaves empty values out, and the contract would be open by omission)
            operation.put("security", signedIn ? List.of(Map.of(scheme, List.of())) : List.of(Map.of()));
            if (!roles.isEmpty()) operation.put("x-roles", roles);
            if (!signedIn) operation.put("x-public", true);
            @SuppressWarnings("unchecked")
            var path = (Map<String, Object>) paths.computeIfAbsent(api.path(), k -> new LinkedHashMap<String, Object>());
            path.put(api.method().toLowerCase(), operation);
        }
        doc.put("paths", paths);
        schemas.put("Problem", PROBLEM);
        var components = new LinkedHashMap<String, Object>();
        components.put("schemas", schemas);
        if (secured) components.put("securitySchemes", Map.of(scheme, "bearerAuth".equals(scheme)
                ? ordered("type", "http", "scheme", "bearer", "bearerFormat", "JWT",
                        "description", "A JWT access token issued by the identity provider of the model and validated"
                                + " by the service as an OAuth 2.0 resource server (signature against the issuer's keys,"
                                + " issuer and expiry), following the JWT best current practices of RFC 8725.")
                : ordered("type", "http", "scheme", "basic",
                        "description", "The local development login (the model declares no identity provider)."
                                + " For production, declare an identity provider and the service validates its"
                                + " bearer tokens instead.")));
        doc.put("components", components);
        return doc;
    }

    /** What a query answers: a row, all of them, or a page of them. */
    private static Map<String, Object> answer(Served served) {
        Map<String, Object> row = ordered("$ref", "#/components/schemas/" + served.schema());
        return switch (served.kind()) {
            case "Single" -> row;
            case "List" -> ordered("type", "array", "maxItems", Integer.MAX_VALUE, "items", row);
            default -> ordered("type", "object", "properties", ordered("page", ordered("type", "object", "properties", ordered(
                    "pageNumber", basicProperty("integer"), "pageSize", basicProperty("integer"),
                    "totalElements", ordered("type", "integer", "format", "int64", "minimum", 0, "maximum", Long.MAX_VALUE),
                    "content", ordered("type", "array", "maxItems", Integer.MAX_VALUE, "items", row)))));
        };
    }

    /** What an operation takes in its address: what its path names, what a query is asked with, or a command without a body. */
    private static List<Map<String, Object>> parameters(Api api, Map<?, ?> command) {
        var out = new ArrayList<Map<String, Object>>();
        var text = ordered("type", "string", "maxLength", 255);
        var named = new java.util.HashSet<String>();
        var inPath = java.util.regex.Pattern.compile("\\{([^}]+)}").matcher(api.path());
        while (inPath.find()) if (named.add(inPath.group(1))) out.add(ordered("name", inPath.group(1), "in", "path", "required", true, "schema", text));
        if (api.served() == null) return out;
        switch (api.served().kind()) {
            case "Single" -> {
                if (named.add("id")) out.add(ordered("name", "id", "in", "query", "required", true, "schema", text));
            }
            case "List", "Page" -> {
                out.add(ordered("name", "search", "in", "query", "description", "The text a row has to have.", "schema", text));
                if (api.served().kind().equals("Page")) {
                    out.add(ordered("name", "page", "in", "query", "description", "The first one is 0.",
                            "schema", ordered("type", "integer", "format", "int32", "minimum", 0, "maximum", Integer.MAX_VALUE, "default", 0)));
                    out.add(ordered("name", "size", "in", "query", "schema", ordered("type", "integer", "format", "int32", "minimum", 1, "maximum", Integer.MAX_VALUE, "default", 20)));
                }
            }
            case "useCase" -> {
                if (command == null || !List.of("GET", "DELETE").contains(api.method())) return out;
                var required = command.get("required") instanceof List<?> r ? r : List.of();
                ((Map<?, ?>) command.get("properties")).forEach((name, schema) -> {
                    if (!named.add(String.valueOf(name))) return;
                    var parameter = ordered("name", name, "in", "query");
                    if (required.contains(name)) parameter.put("required", true);
                    parameter.put("schema", schema);
                    out.add(parameter);
                });
            }
            default -> { }
        }
        return out;
    }

    /** The JSON schema of a row of a query: its id and its fields, any of which may be empty. */
    public static Map<String, Object> rowSchema(ModelEntity model, Function<String, ModelEntity> models, java.util.function.Predicate<ModelFieldEntity> holds) {
        var fields = (Map<?, ?>) record(model, false, "id", ordered("type", "string", "maxLength", 255), holds, models, new LinkedHashMap<>()).get("properties");
        var properties = ordered("id", ordered("type", "string", "maxLength", 255));
        fields.forEach((name, schema) -> {
            if ("id".equals(name)) return;
            @SuppressWarnings("unchecked") var property = new LinkedHashMap<>((Map<String, Object>) schema);
            property.put("nullable", true);
            properties.put(String.valueOf(name), property);
        });
        return ordered("type", "object", "properties", properties, "required", List.of("id"));
    }

    /**
     * The error body: an RFC 9457 problem document ({@code ProblemDetail}) for what the service rejects
     * itself — validations and business rules —, or Spring Boot's error body (timestamp, status, error,
     * message, path) for what fails before the use case runs. Every member is optional, so both read.
     */
    private static final Map<String, Object> PROBLEM = ordered("type", "object",
            "description", "An RFC 9457 problem document, or Spring Boot's error body for errors raised before the use case runs.",
            "properties", ordered(
                    "type", ordered("type", "string", "maxLength", 2048),
                    "title", ordered("type", "string", "maxLength", 512),
                    "status", ordered("type", "integer", "format", "int32", "minimum", 100, "maximum", 599),
                    "detail", ordered("type", "string", "maxLength", 8192),
                    "instance", ordered("type", "string", "maxLength", 2048),
                    "timestamp", ordered("type", "string", "format", "date-time", "maxLength", 64),
                    "error", ordered("type", "string", "maxLength", 512),
                    "message", ordered("type", "string", "maxLength", 8192),
                    "path", ordered("type", "string", "maxLength", 2048)));

    private static Map<String, Object> error(String description) {
        // ordered: Map.of iterates in a different order on each run, and the generated file must not change
        return ordered("description", description, "content", ordered(
                "application/problem+json", Map.of("schema", Map.of("$ref", "#/components/schemas/Problem")),
                "application/json", Map.of("schema", Map.of("$ref", "#/components/schemas/Problem"))));
    }

    private static Map<String, Object> info(String title, String description, ServiceContract contract) {
        var info = ordered("title", title, "version", "1.0", "description", description);
        if (contract != null && contract.owner() != null && !contract.owner().isBlank()) {
            info.put("contact", Map.of("name", contract.owner().trim()));
        }
        return info;
    }

    private static List<Map<String, Object>> servers(ServiceContract contract) {
        var out = new ArrayList<Map<String, Object>>();
        if (contract == null || contract.servers() == null) return out;
        for (var server : contract.servers()) {
            if (server.url() == null || server.url().isBlank()) continue;
            var url = server.url().trim();
            var environment = server.environment() == null ? "" : server.environment().trim().toUpperCase(java.util.Locale.ROOT);
            var label = switch (environment) {
                case "PROD", "PRODUCTION" -> "Production";
                case "STAGING", "STAGE", "PRE", "PREPROD" -> "Staging";
                case "DEV", "DEVELOPMENT", "TEST", "QA" -> "Development and test";
                case "" -> "Every environment, production included";
                default -> server.environment().trim() + " environment";
            };
            var description = label
                    + (server.description() != null && !server.description().isBlank() ? ": " + server.description().trim() : "");
            // a declared URL is published through an ingress (k8s manifests): an outside audience
            out.add(ordered("url", url.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*") ? url : "https://" + url,
                    "description", description, "x-internal", new Kept(false)));
        }
        return out;
    }

    /**
     * A command or result record as JSON: the fields the generated record has
     * ({@code usecase-command.ftl}, {@code usecase-result.ftl}) — a basic field with its type, a JSON array
     * as a string, a model it holds, a reference as its id ({@code <field>Id}) — and, for a command, the model's validations.
     * Without a model, the record has the one field the template gives it.
     */
    private static Map<String, Object> record(ModelEntity model, boolean command, String defaultField, Map<String, Object> defaultSchema,
                                              java.util.function.Predicate<ModelFieldEntity> holds, Function<String, ModelEntity> models,
                                              Map<String, Object> schemas) {
        var properties = new LinkedHashMap<String, Object>();
        var required = new ArrayList<String>();
        var fields = model == null || model.fields() == null ? List.<ModelFieldEntity>of() : model.fields();
        if (fields.isEmpty()) {
            properties.put(defaultField != null ? defaultField : "id",
                    defaultSchema != null ? defaultSchema : ordered("type", "string", "maxLength", 255));
        }
        for (var field : fields) {
            var type = field.type() == null ? "string" : field.type().name();
            String name = field.name();
            Map<String, Object> property;
            var basic = field.basicType();
            if (basic && !"array".equals(type)) {
                property = basicProperty(type);
                if (command) {
                    var text = "string".equals(property.get("type"));
                    var constraints = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode
                            .FieldConstraints.jsonSchema(field, text);
                    property.putAll(constraints);
                }
            } else if ("array".equals(type)) {
                property = ordered("type", "string", "description",
                        "A JSON array" + (field.modelId() != null && !field.modelId().isBlank() ? " of " + field.modelId() + " items" : "") + ".", "maxLength", 1_000_000);
            } else if (holds.test(field)) {
                // it comes as the object it is (or as its JSON text), and is answered as its text
                var held = models.apply(field.modelId());
                if (command) schema(held, models, schemas);
                property = command ? ordered("$ref", "#/components/schemas/" + held.name())
                        : ordered("type", "string", "description", "A " + held.name() + ", as JSON.", "maxLength", 1_000_000);
            } else {
                if (field.enumId() == null || field.enumId().isBlank()) name = name + "Id";
                property = ordered("type", "string");
            }
            if ("string".equals(property.get("type")) && !property.containsKey("maxLength") && !property.containsKey("format")) {
                // the column of a text field holds 255 characters unless the model says otherwise
                if (!field.longText()) property.put("maxLength", 255);
            }
            properties.put(name, property);
            if (command && io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode
                    .FieldConstraints.required(field)) required.add(name);
        }
        var schema = ordered("type", "object", "properties", properties);
        if (!required.isEmpty()) schema.put("required", required);
        return schema;
    }

    private static Map<String, Object> basicProperty(String type) {
        return switch (type) {
            case "integer" -> ordered("type", "integer", "format", "int32", "minimum", Integer.MIN_VALUE, "maximum", Integer.MAX_VALUE);
            case "number", "money" -> ordered("type", "number");
            case "bool" -> ordered("type", "boolean");
            case "date" -> ordered("type", "string", "format", "date", "maxLength", 10);
            case "dateTime" -> ordered("type", "string", "format", "date-time", "maxLength", 35);
            case "time" -> ordered("type", "string", "pattern", "^\\d{2}:\\d{2}(:\\d{2}(\\.\\d{1,9})?)?$", "maxLength", 18);
            default -> ordered("type", "string");
        };
    }

    /** The catalogue of the system, for tools: the inventory, with every topic's producers and consumers. */
    public static Map<String, Object> json(Inventory inventory) {
        var topics = new java.util.TreeMap<String, Map<String, Object>>();
        for (var p : inventory.published()) {
            @SuppressWarnings("unchecked") var producers = (TreeSet<String>) topic(topics, p.topic()).computeIfAbsent("producers", k -> new TreeSet<String>());
            producers.add(p.service());
            topic(topics, p.topic()).put("event", p.event());
        }
        for (var c : inventory.consumed()) {
            @SuppressWarnings("unchecked") var consumers = (TreeSet<String>) topic(topics, c.topic()).computeIfAbsent("consumers", k -> new TreeSet<String>());
            consumers.add(c.consumer() + " (" + c.kind() + " " + c.name() + ")");
        }
        return ordered("project", inventory.project(), "apis", inventory.apis(), "topics", topics);
    }

    /** The catalogue of the system, for people. */
    public static String markdown(Inventory inventory) {
        var md = new StringBuilder();
        md.append("# ").append(inventory.project()).append(" — APIs and events\n\n")
                .append("Generated by modux from the model: what each service offers and what travels between them.\n\n");
        md.append("## APIs\n\n");
        if (inventory.apis().isEmpty()) md.append("None: nothing is exposed over REST.\n\n");
        else {
            md.append("| Service | Operation | Use case | Version | Roles |\n|---|---|---|---|---|\n");
            inventory.apis().forEach(a -> md.append("| ").append(a.service()).append(" | `").append(a.method()).append(' ')
                    .append(a.path()).append("` | ").append(a.title() != null && !a.title().isBlank() ? a.title() : a.useCase())
                    .append(" | ").append(versionOf(inventory, a)).append(" | ")
                    .append(a.roles() == null ? "" : String.join(", ", a.roles())).append(" |\n"));
            md.append('\n');
        }
        md.append("## Events\n\n");
        @SuppressWarnings("unchecked") var topics = (Map<String, Map<String, Object>>) json(inventory).get("topics");
        if (topics.isEmpty()) md.append("None.\n");
        else {
            md.append("| Topic | Event | Published by | Consumed by |\n|---|---|---|---|\n");
            topics.forEach((topic, t) -> md.append("| `").append(topic).append("` | ")
                    .append(t.getOrDefault("event", "")).append(t.get("event") == null || inventory.contracts().told(List.of("event:" + t.get("event"))).isEmpty() ? ""
                            : " (" + inventory.contracts().told(List.of("event:" + t.get("event"))) + ")").append(" | ")
                    .append(join(t.get("producers"), "(outside the system)")).append(" | ")
                    .append(join(t.get("consumers"), "—")).append(" |\n"));
        }
        return md.toString();
    }

    private static String join(Object values, String none) {
        if (!(values instanceof java.util.Collection<?> c) || c.isEmpty()) return none;
        return String.join(", ", c.stream().map(String::valueOf).toList());
    }

    private static Map<String, Object> topic(Map<String, Map<String, Object>> topics, String name) {
        return topics.computeIfAbsent(name, k -> new LinkedHashMap<>());
    }

    private static Map<String, Object> message(String name, String modelId, String description,
                                               Function<String, ModelEntity> models, Map<String, Object> schemas,
                                               Map<String, Object> avro, String topic) {
        var message = new LinkedHashMap<String, Object>();
        message.put("name", name);
        if (description != null && !description.isBlank()) message.put("summary", description);
        if (avro != null) {
            message.put("contentType", "application/vnd.apache.avro+binary");
            message.put("schemaFormat", "application/vnd.apache.avro;version=1.9.0");
            message.put("x-schema-registry-subject", topic + "-value");
            // The model YAML writer drops empty map values. Avro defaults must retain explicit nulls.
            message.put("payload", new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(avro));
            return message;
        }
        message.put("contentType", "application/json");
        var model = modelId == null ? null : models.apply(modelId);
        if (model != null) {
            schema(model, models, schemas);
            message.put("payload", Map.of("$ref", "#/components/schemas/" + model.name()));
        }
        return message;
    }

    /** A model as a JSON schema in {@code schemas}, and the models it nests. */
    public static void schema(ModelEntity model, Function<String, ModelEntity> models, Map<String, Object> schemas) {
        if (schemas.containsKey(model.name())) return;
        var properties = new LinkedHashMap<String, Object>();
        schemas.put(model.name(), ordered("type", "object", "properties", properties));
        for (var field : model.fields() == null ? List.<ModelFieldEntity>of() : model.fields()) {
            properties.put(field.name(), property(field, models, schemas));
        }
    }

    private static Object property(ModelFieldEntity field, Function<String, ModelEntity> models, Map<String, Object> schemas) {
        var type = field.type() == null ? "string" : field.type().name();
        if (field.modelId() != null && !field.modelId().isBlank()) {
            var nested = models.apply(field.modelId());
            if (nested != null) {
                schema(nested, models, schemas);
                var ref = Map.of("$ref", "#/components/schemas/" + nested.name());
                return "array".equals(type) ? ordered("type", "array", "items", ref) : ref;
            }
        }
        return switch (type) {
            case "integer" -> Map.of("type", "integer");
            case "number", "money" -> Map.of("type", "number");
            case "bool" -> Map.of("type", "boolean");
            case "date" -> ordered("type", "string", "format", "date");
            case "dateTime" -> ordered("type", "string", "format", "date-time");
            case "array" -> ordered("type", "array", "items", Map.of("type", "string"));
            default -> Map.of("type", "string");
        };
    }

    /** The use case's Java type name, as the generator derives it (letters and digits, each word capitalised). */
    private static String typeName(String name) {
        if (name == null || name.isBlank()) return "Type";
        var sb = new StringBuilder();
        var upperNext = true;
        for (var c : name.toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                sb.append(upperNext ? Character.toUpperCase(c) : c);
                upperNext = false;
            } else {
                upperNext = true;
            }
        }
        if (sb.isEmpty()) return "Type";
        return Character.isDigit(sb.charAt(0)) ? "_" + sb : sb.toString();
    }

    /** A value the YAML writer must keep although it reads as empty or default ({@code false}). */
    private record Kept(Object value) implements com.fasterxml.jackson.databind.JsonSerializable {
        @Override
        public void serialize(com.fasterxml.jackson.core.JsonGenerator gen,
                              com.fasterxml.jackson.databind.SerializerProvider serializers) throws java.io.IOException {
            gen.writeObject(value);
        }

        @Override
        public void serializeWithType(com.fasterxml.jackson.core.JsonGenerator gen,
                                      com.fasterxml.jackson.databind.SerializerProvider serializers,
                                      com.fasterxml.jackson.databind.jsontype.TypeSerializer typeSer) throws java.io.IOException {
            serialize(gen, serializers);
        }
    }

    private static String lowerFirst(String s) {
        return s == null || s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private static Map<String, Object> ordered(Object... keysAndValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keysAndValues.length; i += 2) map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return map;
    }
}
