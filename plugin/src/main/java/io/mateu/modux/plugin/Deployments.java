package io.mateu.modux.plugin;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

/** One row per modeled service. A missing observation and an observed empty rollout are different. */
record Deployments(List<String> environments, List<Row> services) {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    record Row(String serviceId, String name, List<Cell> deployments) {}
    private record Key(String service, String environment) {}
    enum Status { UNKNOWN, STOPPED, MIXED, RUNNING, MATCH, DRIFT }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Cell(String environment, String desired, List<String> versions, String observedAt, String source) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public Status status() {
            if (versions == null) return Status.UNKNOWN;
            if (versions.isEmpty()) return Status.STOPPED;
            if (versions.size() > 1) return Status.MIXED;
            if (desired == null) return Status.RUNNING;
            return desired.equals(versions.getFirst()) ? Status.MATCH : Status.DRIFT;
        }
    }

    static Deployments read(ModuxModel model, Path snapshot) throws IOException {
        var names = new TreeMap<String, String>();
        for (var service : model.data().services()) {
            var id = required(service.id(), "service id");
            if (names.put(id, service.name() == null ? id : service.name()) != null)
                throw new IllegalArgumentException("Duplicate service " + id);
        }
        var environments = new LinkedHashSet<String>();
        var deployments = model.data().deployments();
        if (deployments.isEmpty()) deployments = model.data().projects().stream().map(DeploymentEntity::fromLegacy).toList();
        for (var deployment : deployments) {
            // two deployments may share an environment; one that names it twice is a mistake
            var own = new HashSet<String>();
            for (var config : deployment.environments()) {
                var name = required(config.environment(), "model environment");
                environments.add(name);
                if (!own.add(name)) throw new IllegalArgumentException("Duplicate model environment " + name);
            }
        }
        var observations = new HashMap<Key, Cell>();
        if (snapshot != null) {
            var root = JSON.readTree(snapshot.toFile());
            fields(root, Set.of("environments", "deployments"));
            environments.addAll(strings(root.path("environments"), "environments"));
            if (!root.path("deployments").isArray()) throw new IllegalArgumentException("Expected a deployments array");
            for (var item : root.path("deployments")) {
                fields(item, Set.of("serviceId", "environment", "desired", "versions", "observedAt", "source"));
                var service = required(item.path("serviceId").textValue(), "serviceId");
                var env = required(item.path("environment").textValue(), "environment");
                if (!names.containsKey(service)) throw new IllegalArgumentException("Unknown service " + service);
                if (!environments.contains(env)) throw new IllegalArgumentException("Unknown environment " + env);
                var versions = item.has("versions") ? strings(item.get("versions"), "versions") : null;
                var timestamp = optional(item, "observedAt");
                if (versions != null) required(timestamp, "observedAt");
                if (timestamp != null) {
                    try {
                        OffsetDateTime.parse(timestamp);
                    } catch (DateTimeParseException e) {
                        throw new IllegalArgumentException("Expected ISO observedAt with offset for " + service + "/" + env, e);
                    }
                }
                var cell = new Cell(env, optional(item, "desired"), versions, timestamp, optional(item, "source"));
                if (observations.put(new Key(service, env), cell) != null)
                    throw new IllegalArgumentException("Duplicate deployment " + service + "/" + env);
            }
        }
        var rows = new ArrayList<Row>();
        names.forEach((id, name) -> rows.add(new Row(id, name, environments.stream()
                .map(env -> observations.getOrDefault(new Key(id, env), new Cell(env, null, null, null, null)))
                .toList())));
        return new Deployments(List.copyOf(environments), rows);
    }

    private static void fields(JsonNode node, Set<String> allowed) {
        if (!node.isObject()) throw new IllegalArgumentException("Expected an object");
        node.fieldNames().forEachRemaining(field -> {
            if (!allowed.contains(field)) throw new IllegalArgumentException("Unexpected field " + field);
        });
    }

    private static String optional(JsonNode item, String key) {
        return item.has(key) ? required(item.get(key).textValue(), key) : null;
    }

    private static String required(String value, String key) {
        if (value == null || value.isBlank() || !value.equals(value.strip()))
            throw new IllegalArgumentException("Expected a non-blank string without outer whitespace for " + key);
        return value;
    }

    private static List<String> strings(JsonNode array, String key) {
        if (!array.isArray()) throw new IllegalArgumentException("Expected an array for " + key);
        var values = new LinkedHashSet<String>();
        for (var item : array) {
            var value = required(item.textValue(), key);
            if (!values.add(value)) throw new IllegalArgumentException("Duplicate value in " + key + ": " + value);
        }
        return List.copyOf(values);
    }

    void check(String environment, Duration maxAge, Instant now) {
        if (environment != null && !environments.contains(environment))
            throw new IllegalArgumentException("Unknown deployment environment " + environment);
        int targets = 0;
        var problems = new ArrayList<String>();
        for (var row : services) for (var cell : row.deployments()) {
            if (environment != null && !environment.equals(cell.environment())) continue;
            var key = row.serviceId() + "/" + cell.environment();
            if (cell.desired() != null) {
                targets++;
                if (maxAge != null && cell.versions() != null) {
                    var age = Duration.between(OffsetDateTime.parse(cell.observedAt()).toInstant(), now);
                    if (age.isNegative()) problems.add(key + " observed in the future at " + cell.observedAt());
                    else if (age.compareTo(maxAge) > 0)
                        problems.add(key + " stale observation at " + cell.observedAt() + " (maxAge " + maxAge + ")");
                }
            }
            if (cell.status() == Status.MIXED || cell.desired() != null && cell.status() != Status.MATCH)
                problems.add(key + " " + cell.status());
        }
        if (!problems.isEmpty()) throw new IllegalStateException("Check deployments: " + String.join(", ", problems));
        if (targets == 0) throw new IllegalStateException("No desired versions to check");
    }

    String json() throws IOException {
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(this) + "\n";
    }

    String markdown() {
        var out = new StringBuilder("# Deployment versions\n\n| Service |");
        for (var env : environments) out.append(" ").append(escape(env)).append(" |");
        out.append("\n|").append(" --- |".repeat(environments.size() + 1)).append("\n");
        for (var row : services) {
            out.append("| ").append(escape(row.name())).append(" (").append(escape(row.serviceId())).append(") |");
            for (var cell : row.deployments()) {
                out.append(" **").append(cell.status()).append("**");
                if (cell.versions() != null && !cell.versions().isEmpty())
                    out.append(" ").append(escape(String.join(", ", cell.versions())));
                if (cell.desired() != null) out.append("<br>Desired: ").append(escape(cell.desired()));
                if (cell.observedAt() != null) out.append("<br>").append(escape(cell.observedAt()));
                if (cell.source() != null) out.append("<br>Source: ").append(escape(cell.source()));
                out.append(" |");
            }
            out.append("\n");
        }
        return out.toString();
    }

    private static String escape(String text) {
        return text.replaceAll("[\\r\\n]+", " ").replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("|", "&#124;").replaceAll("([\\\\`*_\\[\\]~])", "\\\\$1");
    }
}
