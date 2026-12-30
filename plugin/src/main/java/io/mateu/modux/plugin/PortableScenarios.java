package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ModuleTopology;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.PortableBackend;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/** Execute the examples the model supplies. Never derive the expected answer from the mapping under test. */
final class PortableScenarios {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Pattern NON_BLANK = Pattern.compile("\\P{IsWhite_Space}");
    private static final Pattern ROUTE = Pattern.compile("/[a-zA-Z0-9_-]+(/[a-zA-Z0-9_-]+)+");
    private static final int MAX_BYTES = 1024 * 1024;

    private PortableScenarios() {}

    /** Use exactly the module ownership rules used by the generator, including split contexts. */
    static List<Check> plan(ModuxModel model, ServiceEntity service) {
        var data = model.data();
        var operations = index(data.useCases());
        var models = index(data.models());
        var modules = index(data.modules());
        var contexts = index(data.boundedContexts());
        var checks = new ArrayList<Check>();
        var keys = new HashSet<String>();
        var routes = new HashSet<String>();
        require(service.moduleIds() != null, "Missing portable service modules");
        for (var moduleId : service.moduleIds()) {
            var module = find(modules, moduleId);
            var context = find(contexts, module.boundedContextId());
            var keep = ModuleTopology.effectiveElementIds(data.modules(), context, module);
            if (module.equals(ModuleTopology.mainModuleOf(data.modules(), context.id()))) {
                require(empty(context.bddScenarios()), "Cannot execute context BDD on a portable runtime");
            }
            if (context.useCaseIds() == null) continue;
            for (var id : context.useCaseIds()) {
                if (!keep.contains(id)) continue;
                var operation = find(operations, id);
                require(validId(id) && operation.exposedAsRest()
                                && empty(operation.allowedRoles()) && !operation.policy()
                                && (operation.permissionId() == null || operation.permissionId().isBlank())
                                && (operation.restHttpMethod() == null || operation.restHttpMethod().isBlank()
                                    || "POST".equalsIgnoreCase(operation.restHttpMethod())),
                        "Portable scenarios require supported POST operations");
                var route = GenerateCodeUseCase.restPathOf(operation);
                require(ROUTE.matcher(route).matches() && routes.add(route), "Invalid or duplicate portable route");
                require(!empty(operation.scenarios()), "Each portable operation needs a scenario with when and result");
                var request = find(models, operation.inputModelId());
                var answer = find(models, operation.outputModelId());
                for (var scenario : operation.scenarios()) {
                    require(scenario != null && validId(scenario.id()), "Invalid portable scenario identity");
                    var key = id + "/" + scenario.id();
                    require(keys.add(key), "Duplicate portable scenario identity");
                    require(scenario.given().isEmpty() && scenario.then().isEmpty(),
                            "Cannot verify given or then facts over portable HTTP");
                    var input = payload(request, scenario.when(), true);
                    var output = payload(answer, scenario.result(), false);
                    var grant = grant(service.targetProfile(), operation.publicAccess(), operation.allowedScopes(), input);
                    checks.add(new Check(key, route, input, output, grant));
                }
            }
        }
        require(!checks.isEmpty(), "No portable scenarios to run");
        return List.copyOf(checks);
    }

    /** The model chooses the scope field. Its value must be a concrete scope, never a global grant. */
    private static PortableTestIdentity.Grant grant(String profile, boolean publicAccess, List<String> scopes,
                                                    Map<String, Object> input) {
        if (publicAccess) {
            require(empty(scopes), "Public operations cannot declare a scope");
            return null;
        }
        PortableBackend.of(profile).accessFile(); // The same closed set as runtime staging.
        require(!empty(scopes) && scopes.size() == 1 && scopes.getFirst() != null,
                "Expected one supported Modux Access rule");
        var parts = scopes.getFirst().split(":", -1);
        require(parts.length == 4 && parts[0].equals("modux-access"), "Unsupported scope rule");
        if (parts[3].equals("*")) return new PortableTestIdentity.Grant(parts[1], parts[2], "*");
        var scope = input.get(parts[3]);
        require(scope instanceof String value && value.matches("[a-z][a-z0-9_-]*:[a-z0-9_-]+"),
                "Provide a concrete scope in the scenario input");
        return new PortableTestIdentity.Grant(parts[1], parts[2], (String) scope);
    }

    private static boolean empty(List<?> list) {
        return list == null || list.isEmpty();
    }

    private static boolean validId(String id) {
        return id != null && !id.isBlank() && !id.contains("/") && id.chars().noneMatch(Character::isISOControl);
    }

    private static <T extends Identifiable> Map<String, T> index(List<T> items) {
        var index = new HashMap<String, T>();
        if (items != null) {
            for (var item : items) {
                require(index.put(item.id(), item) == null, "Ambiguous portable scenario reference");
            }
        }
        return index;
    }

    private static <T> T find(Map<String, T> index, String id) {
        require(id != null && index.containsKey(id), "Missing portable scenario reference");
        return index.get(id);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }

    private static Map<String, Object> payload(ModelEntity model, Map<String, String> values, boolean input) {
        var fields = model.fields();
        require(!empty(fields) && values.size() == fields.size(), "Specify all portable when and result fields");
        var result = new HashMap<String, Object>();
        for (var field : fields) {
            var value = values.get(field.name());
            require(field.basicType() && !field.isEnum() && !Boolean.TRUE.equals(field.collection())
                            && field.type() != null && value != null && !result.containsKey(field.name()),
                    "Expected one scalar value per portable field name");
            Object scalar = switch (field.type()) {
                case string -> {
                    require(StandardCharsets.UTF_8.newEncoder().canEncode(value), "Invalid portable string");
                    require(!input || NON_BLANK.matcher(value).find(), "Blank portable string input");
                    yield value;
                }
                case integer -> {
                    require(value.matches("0|-?[1-9][0-9]{0,9}"), "Expected a canonical portable integer");
                    long number = Long.parseLong(value);
                    require(number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE, "Expected a signed 32-bit integer");
                    yield (int) number;
                }
                case bool -> {
                    require(value.equals("true") || value.equals("false"), "Expected true or false");
                    yield Boolean.valueOf(value);
                }
                default -> throw new IllegalArgumentException("Unsupported portable scenario field type");
            };
            result.put(field.name(), scalar);
        }
        return Map.copyOf(result);
    }

    /** Only these fixed diagnostics and numeric statuses may appear in the report. */
    static final class Failure extends IOException {
        private Failure(String message) { super(message); }
    }

    record Check(String key, String route, Map<String, Object> input, Map<String, Object> expected,
                 PortableTestIdentity.Grant grant) {
        @Override public String toString() { return "Portable HTTP check"; }

        void run(URI baseUri, PortableTestIdentity identity) throws Exception {
            String token = null;
            if (grant != null) {
                post(baseUri, input, 401, null);
                post(baseUri, input, 403, identity.denied(grant));
                post(baseUri, input, 403, identity.missingPermission(grant));
                token = identity.allowed(grant);
            }
            var response = post(baseUri, input, 200, token);
            try {
                var text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(response));
                if (JSON.valueToTree(expected).equals(JSON.readTree(text.toString()))) return;
            } catch (IOException malformed) {
                throw new Failure("Invalid JSON response");
            }
            throw new Failure("Unexpected HTTP response fields or values");
        }

        /** Every portable input has at least one required field. */
        void rejectInvalid(URI baseUri, PortableTestIdentity identity) throws Exception {
            post(baseUri, Map.of(), 400, grant == null ? null : identity.allowed(grant));
        }

        private byte[] post(URI baseUri, Map<String, Object> body, int status, String token) throws Failure, InterruptedException {
            if (baseUri.getPort() <= 0 || baseUri.getPort() > 65535
                    || !baseUri.toString().matches("http://127\\.0\\.0\\.1:[0-9]+/?")
                    || !ROUTE.matcher(route).matches()) throw new Failure("Invalid local scenario destination");
            var client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
                    .followRedirects(HttpClient.Redirect.NEVER).version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(3)).build();
            try {
                var builder = HttpRequest.newBuilder(baseUri.resolve(route)).header("Content-Type", "application/json");
                if (token != null) builder.header("Authorization", "Bearer " + token);
                var request = builder
                        .POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body))).build();
                var bytes = new ByteArrayOutputStream();
                var pending = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArrayConsumer(chunk ->
                        chunk.ifPresent(data -> {
                            if (data.length > MAX_BYTES - bytes.size()) throw new IllegalStateException();
                            bytes.writeBytes(data);
                        })));
                // Bound the entire exchange, including a stalled response body.
                var response = pending.get(15, TimeUnit.SECONDS);
                if (response.statusCode() != status)
                    throw new Failure("Expected HTTP " + status + ", received HTTP " + response.statusCode());
                if (status == 200 && !response.headers().firstValue("Content-Type").orElse("")
                        .split(";", 2)[0].strip().equalsIgnoreCase("application/json"))
                    throw new Failure("Expected an application/json response");
                return bytes.toByteArray();
            } catch (TimeoutException timeout) {
                throw new Failure("Timed out waiting for portable HTTP response");
            } catch (ExecutionException | com.fasterxml.jackson.core.JsonProcessingException failure) {
                throw new Failure("Portable HTTP exchange failed or exceeded response size limit");
            } finally {
                client.shutdownNow();
            }
        }
    }
}
