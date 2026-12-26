package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * The change log of a system: two {@code catalog.json} — a baseline (the last published) and the
 * current one — compared for what their consumers and their data depend on. Each change is
 * classified as in {@code docs/design/model-evolution.md}:
 * <ul>
 *   <li><b>BREAKING</b>: a consumer or existing data breaks — an API or event removed, a path,
 *       method or topic changed, a field a consumer reads removed or retyped, a required field a
 *       caller must now send, a role that no longer may call, an aggregate field removed or
 *       retyped, a command or state removed;</li>
 *   <li><b>NEEDS_DEFAULT</b>: existing data needs a value — a required field added to an aggregate;</li>
 *   <li><b>SAFE</b>: nobody breaks — something added, an optional field added, a field callers no
 *       longer need to send.</li>
 * </ul>
 * A baseline from before the contracts were in the catalogue compares APIs and events by their
 * operation and topic only.
 */
public final class CatalogDiff {

    public static final String BREAKING = "BREAKING";
    public static final String NEEDS_DEFAULT = "NEEDS_DEFAULT";
    public static final String SAFE = "SAFE";

    private CatalogDiff() {
    }

    public static List<SystemCatalog.Change> diff(JsonNode baseline, JsonNode current) {
        var changes = new ArrayList<SystemCatalog.Change>();
        services(baseline, current, changes);
        apis(baseline, current, changes);
        events(baseline, current, changes);
        aggregates(baseline, current, changes);
        // the worst first, then by area and element
        var order = List.of(BREAKING, NEEDS_DEFAULT, SAFE);
        changes.sort(java.util.Comparator.comparing((SystemCatalog.Change c) -> order.indexOf(c.level()))
                .thenComparing(SystemCatalog.Change::area).thenComparing(SystemCatalog.Change::element));
        return changes;
    }

    // ─── Services ────────────────────────────────────────────────────────────

    private static void services(JsonNode before, JsonNode after, List<SystemCatalog.Change> out) {
        var old = byName(before.path("services"), "name");
        var now = byName(after.path("services"), "name");
        old.keySet().stream().filter(k -> !now.containsKey(k))
                .forEach(k -> out.add(change(BREAKING, "service", k, "removed")));
        now.keySet().stream().filter(k -> !old.containsKey(k))
                .forEach(k -> out.add(change(SAFE, "service", k, "added")));
    }

    // ─── APIs ────────────────────────────────────────────────────────────────

    private static void apis(JsonNode before, JsonNode after, List<SystemCatalog.Change> out) {
        var old = apiIndex(before.path("apis"));
        var now = apiIndex(after.path("apis"));
        var oldContracts = contracts(before, "api");
        var newContracts = contracts(after, "api");
        for (var e : old.entrySet()) {
            var name = e.getKey();
            var was = e.getValue();
            var is = now.get(name);
            if (is == null) {
                out.add(change(BREAKING, "api", name, "removed (" + operation(was) + ")"));
                continue;
            }
            if (!operation(was).equals(operation(is))) {
                out.add(change(BREAKING, "api", name, "moved from " + operation(was) + " to " + operation(is)));
            }
            var oldRoles = texts(was.path("roles"));
            var newRoles = texts(is.path("roles"));
            // no roles = anyone signed in may call it
            if (!oldRoles.isEmpty() || !newRoles.isEmpty()) {
                if (oldRoles.isEmpty()) out.add(change(BREAKING, "api", name, "now restricted to " + String.join(", ", newRoles)));
                else if (!newRoles.isEmpty()) {
                    oldRoles.stream().filter(r -> !newRoles.contains(r))
                            .forEach(r -> out.add(change(BREAKING, "api", name, "role " + r + " may no longer call it")));
                    newRoles.stream().filter(r -> !oldRoles.contains(r))
                            .forEach(r -> out.add(change(SAFE, "api", name, "role " + r + " may call it")));
                } else out.add(change(SAFE, "api", name, "no longer restricted to roles"));
            }
            var c0 = oldContracts.get(name);
            var c1 = newContracts.get(name);
            if (c0 != null && c1 != null) {
                request(name, c0.path("request"), c1.path("request"), out);
                readFields("api", name, "response", c0.path("response"), c1.path("response"), out);
            }
        }
        now.keySet().stream().filter(k -> !old.containsKey(k))
                .forEach(k -> out.add(change(SAFE, "api", k, "added (" + operation(now.get(k)) + ")")));
    }

    /** What a caller sends: a new required field breaks it, a field it need no longer send does not. */
    private static void request(String api, JsonNode before, JsonNode after, List<SystemCatalog.Change> out) {
        var old = byName(before, "name");
        var now = byName(after, "name");
        for (var e : now.entrySet()) {
            var was = old.get(e.getKey());
            var required = e.getValue().path("required").asBoolean();
            if (was == null) {
                out.add(change(required ? BREAKING : SAFE, "api", api,
                        "request: " + (required ? "required" : "optional") + " field " + e.getKey() + " added"));
            } else {
                if (!Objects.equals(was.path("type").asText(), e.getValue().path("type").asText())) {
                    out.add(change(BREAKING, "api", api, "request: field " + e.getKey() + " changed type "
                            + was.path("type").asText() + " → " + e.getValue().path("type").asText()));
                }
                if (required && !was.path("required").asBoolean()) {
                    out.add(change(BREAKING, "api", api, "request: field " + e.getKey() + " is now required"));
                }
            }
        }
        old.keySet().stream().filter(k -> !now.containsKey(k))
                .forEach(k -> out.add(change(SAFE, "api", api, "request: field " + k + " no longer read")));
    }

    /** What a consumer reads (a response, an event): removing or retyping a field breaks it, adding one does not. */
    private static void readFields(String area, String element, String part, JsonNode before, JsonNode after,
                                   List<SystemCatalog.Change> out) {
        var old = byName(before, "name");
        var now = byName(after, "name");
        for (var e : old.entrySet()) {
            var is = now.get(e.getKey());
            if (is == null) out.add(change(BREAKING, area, element, part + ": field " + e.getKey() + " removed"));
            else if (!Objects.equals(e.getValue().path("type").asText(), is.path("type").asText())) {
                out.add(change(BREAKING, area, element, part + ": field " + e.getKey() + " changed type "
                        + e.getValue().path("type").asText() + " → " + is.path("type").asText()));
            }
        }
        now.keySet().stream().filter(k -> !old.containsKey(k))
                .forEach(k -> out.add(change(SAFE, area, element, part + ": field " + k + " added")));
    }

    private static Map<String, JsonNode> apiIndex(JsonNode apis) {
        var index = new LinkedHashMap<String, JsonNode>();
        apis.forEach(a -> index.put(a.path("service").asText() + " " + a.path("useCase").asText(), a));
        return index;
    }

    private static String operation(JsonNode api) {
        return api.path("method").asText() + " " + api.path("path").asText();
    }

    // ─── Events ──────────────────────────────────────────────────────────────

    private static void events(JsonNode before, JsonNode after, List<SystemCatalog.Change> out) {
        var old = eventTopics(before.path("topics"));
        var now = eventTopics(after.path("topics"));
        var oldContracts = contracts(before, "event");
        var newContracts = contracts(after, "event");
        for (var e : old.entrySet()) {
            var event = e.getKey();
            var topic = now.get(event);
            if (topic == null) {
                out.add(change(BREAKING, "event", event, "no longer published (was on " + e.getValue() + ")"));
                continue;
            }
            if (!topic.equals(e.getValue())) {
                out.add(change(BREAKING, "event", event, "moved from topic " + e.getValue() + " to " + topic));
            }
            var c0 = oldContracts.get(event);
            var c1 = newContracts.get(event);
            if (c0 != null && c1 != null) readFields("event", event, "payload", c0.path("response"), c1.path("response"), out);
        }
        now.keySet().stream().filter(k -> !old.containsKey(k))
                .forEach(k -> out.add(change(SAFE, "event", k, "added (on " + now.get(k) + ")")));
    }

    /** The events the system publishes and their topic (a topic published from outside has no producers). */
    private static Map<String, String> eventTopics(JsonNode topics) {
        var index = new LinkedHashMap<String, String>();
        topics.fields().forEachRemaining(t -> {
            var event = t.getValue().path("event").asText(null);
            if (event != null && t.getValue().path("producers").size() > 0) index.putIfAbsent(event, t.getKey());
        });
        return index;
    }

    // ─── Aggregates ──────────────────────────────────────────────────────────

    private static void aggregates(JsonNode before, JsonNode after, List<SystemCatalog.Change> out) {
        var old = byName(before.path("aggregates"), "name");
        var now = byName(after.path("aggregates"), "name");
        for (var e : old.entrySet()) {
            var name = e.getKey();
            var was = e.getValue();
            var is = now.get(name);
            if (is == null) {
                out.add(change(BREAKING, "aggregate", name, "removed"));
                continue;
            }
            if (!Objects.equals(was.path("persistence").asText(), is.path("persistence").asText())) {
                out.add(change(BREAKING, "aggregate", name, "persistence " + was.path("persistence").asText("—")
                        + " → " + is.path("persistence").asText("—")));
            }
            var oldFields = byName(was.path("fields"), "name");
            var newFields = byName(is.path("fields"), "name");
            for (var f : oldFields.entrySet()) {
                var nf = newFields.get(f.getKey());
                if (nf == null) out.add(change(BREAKING, "aggregate", name, "field " + f.getKey() + " removed (its data is lost)"));
                else if (!Objects.equals(type(f.getValue()), type(nf))) {
                    out.add(change(BREAKING, "aggregate", name, "field " + f.getKey() + " changed type "
                            + type(f.getValue()) + " → " + type(nf)));
                } else if (nf.path("required").asBoolean() && !f.getValue().path("required").asBoolean()) {
                    out.add(change(NEEDS_DEFAULT, "aggregate", name, "field " + f.getKey() + " is now required"));
                }
            }
            for (var f : newFields.entrySet()) {
                if (oldFields.containsKey(f.getKey())) continue;
                var required = f.getValue().path("required").asBoolean();
                out.add(change(required ? NEEDS_DEFAULT : SAFE, "aggregate", name,
                        (required ? "required" : "optional") + " field " + f.getKey() + " added"));
            }
            names(was.path("commands"), "name").stream().filter(c -> !names(is.path("commands"), "name").contains(c))
                    .forEach(c -> out.add(change(BREAKING, "aggregate", name, "command " + c + " removed")));
            names(is.path("commands"), "name").stream().filter(c -> !names(was.path("commands"), "name").contains(c))
                    .forEach(c -> out.add(change(SAFE, "aggregate", name, "command " + c + " added")));
            var oldStates = texts(was.path("lifecycle").path("states"));
            var newStates = texts(is.path("lifecycle").path("states"));
            oldStates.stream().filter(st -> !newStates.contains(st))
                    .forEach(st -> out.add(change(BREAKING, "aggregate", name, "state " + st + " removed (data in it is stranded)")));
            newStates.stream().filter(st -> !oldStates.contains(st))
                    .forEach(st -> out.add(change(SAFE, "aggregate", name, "state " + st + " added")));
            var oldInvariants = names(was.path("invariants"), "name");
            names(is.path("invariants"), "name").stream().filter(i -> !oldInvariants.contains(i))
                    .forEach(i -> out.add(change(SAFE, "aggregate", name, "invariant " + i + " added (existing data may not satisfy it)")));
            oldInvariants.stream().filter(i -> !names(is.path("invariants"), "name").contains(i))
                    .forEach(i -> out.add(change(SAFE, "aggregate", name, "invariant " + i + " removed")));
        }
        now.keySet().stream().filter(k -> !old.containsKey(k))
                .forEach(k -> out.add(change(SAFE, "aggregate", k, "added")));
    }

    private static String type(JsonNode field) {
        return field.path("type").asText() + (field.path("collection").asBoolean() ? "[]" : "");
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private static Map<String, JsonNode> contracts(JsonNode catalog, String kind) {
        var index = new LinkedHashMap<String, JsonNode>();
        catalog.path("contracts").forEach(c -> { if (kind.equals(c.path("kind").asText())) index.put(c.path("name").asText(), c); });
        return index;
    }

    private static Map<String, JsonNode> byName(JsonNode array, String key) {
        var index = new LinkedHashMap<String, JsonNode>();
        array.forEach(n -> index.putIfAbsent(n.path(key).asText(), n));
        return index;
    }

    private static TreeSet<String> names(JsonNode array, String key) {
        var names = new TreeSet<String>();
        array.forEach(n -> names.add(n.path(key).asText()));
        return names;
    }

    private static List<String> texts(JsonNode array) {
        var values = new ArrayList<String>();
        array.forEach(n -> values.add(n.asText()));
        return values;
    }

    private static SystemCatalog.Change change(String level, String area, String element, String change) {
        return new SystemCatalog.Change(level, area, element, change);
    }
}
