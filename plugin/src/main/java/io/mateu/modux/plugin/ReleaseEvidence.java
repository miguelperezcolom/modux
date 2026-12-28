package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogDiff;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Bind the exact records selected by Changes to CI's explicit rollout targets, before closing the release. */
record ReleaseEvidence(String schema, String release, String revision, List<Target> targets) {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    // Keep YAML scalar coercion from turning booleans or numbers into reviewer names or rollout evidence.
    static Changes.Entry readRecord(Path file) throws IOException {
        var node = YAML.readTree(file.toFile());
        for (var field : List.of("why", "migration", "deployment", "rollback", "verificationEvidence")) {
            if (node.hasNonNull(field) && !node.get(field).isTextual())
                throw new IllegalArgumentException("Expected text for " + field + " in " + file.getFileName());
        }
        for (var name : node.path("approvedBy")) text(name, "approvedBy");
        return YAML.treeToValue(node, Changes.Entry.class);
    }

    record Target(String serviceId, String environment, String version, List<Approval> changes) {}
    record Approval(String record, String key, List<String> approvedBy, boolean rolloutComplete) {}
    private record Destination(String serviceId, String environment) {}

    static ReleaseEvidence bind(Path bindings, ModuxModel model, String release,
                                List<Changes.Item> items, Map<String, Changes.Entry> entries) throws IOException {
        var root = JSON.readTree(bindings.toFile());
        fields(root, Set.of("revision", "targets"));
        var revision = text(root.path("revision"), "revision");
        if (!revision.matches("[0-9a-f]{40}")) throw new IllegalArgumentException("Expected a full lowercase Git revision");

        var services = new HashSet<String>();
        for (var service : model.data().services()) {
            if (!services.add(service.id())) throw new IllegalArgumentException("Duplicate service ID in model");
        }
        var required = new TreeSet<String>();
        var accepted = new HashMap<String, List<Approval>>();
        var keys = new HashSet<String>();
        for (var item : items) {
            var name = item.acceptedIn();
            if (name == null) continue; // release() still rejects pending changes
            if (!valid(item.key())) throw new IllegalArgumentException("Invalid change key");
            if (!keys.add(item.key())) throw new IllegalArgumentException("Ambiguous change key: " + item.key());
            if (!CatalogDiff.SAFE.equals(item.change().level())) required.add(name);
            var entry = entries.get(name);
            accepted.computeIfAbsent(name, ignored -> new ArrayList<>())
                    .add(new Approval(name, item.key(), entry.approvedBy(), entry.missingRollout().isEmpty()));
        }

        var targets = new ArrayList<Target>();
        var destinations = new HashSet<Destination>();
        for (var target : array(root, "targets")) {
            fields(target, Set.of("serviceId", "environment", "version", "records"));
            var service = text(target.path("serviceId"), "serviceId");
            var environment = text(target.path("environment"), "environment");
            var version = text(target.path("version"), "version");
            if (!services.contains(service)) throw new IllegalArgumentException("Unknown service " + service);
            if (!destinations.add(new Destination(service, environment)))
                throw new IllegalArgumentException("Duplicate release target " + service + "/" + environment);

            var approvals = new ArrayList<Approval>();
            var seen = new HashSet<String>();
            for (var record : array(target, "records")) {
                var name = text(record, "record");
                if (name.contains("/") || name.contains("\\")) throw new IllegalArgumentException("Expected a record filename");
                if (!seen.add(name)) throw new IllegalArgumentException("Duplicate record " + name);
                if (!accepted.containsKey(name))
                    throw new IllegalArgumentException("No current changes accepted in " + name);
                var reviewers = entries.get(name).approvedBy();
                if (reviewers.stream().anyMatch(a -> !valid(a)) || new HashSet<>(reviewers).size() != reviewers.size())
                    throw new IllegalArgumentException("Expected distinct non-blank approvers in " + name);
                required.remove(name);
                approvals.addAll(accepted.get(name));
            }
            targets.add(new Target(service, environment, version, approvals));
        }
        if (!required.isEmpty()) throw new IllegalArgumentException("Missing release targets for " + String.join(", ", required));
        return new ReleaseEvidence("modux.release/v1", release, revision, targets);
    }

    private static void fields(JsonNode node, Set<String> names) {
        if (node == null || !node.isObject() || node.size() != names.size() || !names.stream().allMatch(node::has))
            throw new IllegalArgumentException("Expected exactly these release binding fields: " + String.join(", ", new TreeSet<>(names)));
    }

    private static JsonNode array(JsonNode node, String key) {
        var value = node.path(key);
        if (!value.isArray() || value.isEmpty()) throw new IllegalArgumentException("Expected a non-empty " + key + " array");
        return value;
    }

    private static boolean valid(String value) {
        return value != null && !value.isBlank() && value.equals(value.strip()) && value.chars().noneMatch(Character::isISOControl);
    }

    private static String text(JsonNode node, String key) {
        if (!valid(node.textValue())) throw new IllegalArgumentException("Expected a non-blank label for " + key);
        return node.textValue();
    }
}
