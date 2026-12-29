package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The change log of a system: two {@code catalog.json} — a baseline (the last published) and the
 * current one — compared for what their consumers and their data depend on. Each change is
 * classified as in {@code docs/design/model-evolution.md}:
 * <ul>
 *   <li><b>BREAKING</b>: a consumer or existing data breaks — an API or event removed, a path,
 *       method or topic changed, a field a consumer reads removed or retyped, a required field a
 *       caller must now send, a role that no longer may call, an aggregate field removed or
 *       retyped, a command, state or event emission removed, a lifecycle route changed, a withdrawal date brought forward;</li>
 *   <li><b>NEEDS_DEFAULT</b>: existing data needs a value — a required field added to an aggregate;</li>
 *   <li><b>SAFE</b>: nobody breaks — something added, an optional field added, a field callers no
 *       longer need to send, a contract withdrawn on the day it was announced for.</li>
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
        return diff(baseline, current, LocalDate.now());
    }

    /** @param today what was announced for a day up to this one can be gone: who used it was told */
    static List<SystemCatalog.Change> diff(JsonNode baseline, JsonNode current, LocalDate today) {
        var changes = new ArrayList<SystemCatalog.Change>();
        services(baseline, current, changes);
        apis(baseline, current, today, changes);
        events(baseline, current, today, changes);
        aggregates(baseline, current, today, changes);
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

    private static void apis(JsonNode before, JsonNode after, LocalDate today, List<SystemCatalog.Change> out) {
        // the versions of an API call their operations the same: then each goes by its whole name
        var shared = shared(before, after);
        var old = apiIndex(before, shared);
        var now = apiIndex(after, shared);
        for (var e : old.entrySet()) {
            var name = e.getKey();
            var was = e.getValue();
            var is = now.get(name);
            if (is == null) {
                out.add(gone("api", name, "removed (" + operation(was) + ")", contractOf(before, was), today));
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
            var c0 = contractOf(before, was);
            var c1 = contractOf(after, is);
            if (c0 != null && c1 != null) {
                life("api", name, c0, c1, out);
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

    private static Map<String, JsonNode> apiIndex(JsonNode catalog, Set<String> shared) {
        var index = new LinkedHashMap<String, JsonNode>();
        catalog.path("apis").forEach(a -> {
            var contract = shared.contains(shortName(a)) ? contractOf(catalog, a) : null;
            index.put(contract == null ? shortName(a) : contract.path("name").asText(), a);
        });
        return index;
    }

    private static String shortName(JsonNode api) {
        return api.path("service").asText() + " " + api.path("useCase").asText();
    }

    /** The names more than one operation has, in either catalogue. */
    private static Set<String> shared(JsonNode... catalogs) {
        var shared = new HashSet<String>();
        for (var catalog : catalogs) {
            var seen = new HashSet<String>();
            catalog.path("apis").forEach(a -> { if (!seen.add(shortName(a))) shared.add(shortName(a)); });
        }
        return shared;
    }

    /** The contract of an operation: it is called as its use case or, in an API, with the API and its version in between. */
    private static JsonNode contractOf(JsonNode catalog, JsonNode api) {
        var contracts = contracts(catalog, "api");
        if (contracts.containsKey(shortName(api))) return contracts.get(shortName(api));
        var start = api.path("service").asText() + " ";
        var version = api.path("version").asText("");
        var end = " " + (version.isBlank() ? "" : version + " ") + api.path("useCase").asText();
        return contracts.entrySet().stream().filter(c -> c.getKey().startsWith(start) && c.getKey().endsWith(end))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    // ─── Life cycle ──────────────────────────────────────────────────────────

    /** What is no longer there: it breaks who uses it, unless the released contract had said it would be gone by now. */
    private static SystemCatalog.Change gone(String area, String element, String how, JsonNode contract, LocalDate today) {
        var date = sunset(contract);
        if (date == null) return change(BREAKING, area, element, how);
        return date.isAfter(today) ? change(BREAKING, area, element, how + " before its date, " + date)
                : change(SAFE, area, element, how + ", as announced for " + date);
    }

    /** What is said about its end: a day that comes earlier than promised breaks who had planned for the other one. */
    private static void life(String area, String element, JsonNode before, JsonNode after, List<SystemCatalog.Change> out) {
        var was = sunset(before);
        var is = sunset(after);
        if (!Objects.equals(was, is)) {
            if (is == null) out.add(change(SAFE, area, element, "no longer withdrawn on " + was));
            else if (was == null) out.add(change(SAFE, area, element, "to be withdrawn on " + is));
            else out.add(change(is.isBefore(was) ? BREAKING : SAFE, area, element, "to be withdrawn on " + is + ", not on " + was));
        } else if (!before.path("state").asText("").equals(after.path("state").asText(""))) {
            out.add(change(SAFE, area, element, after.path("state").asText("").isEmpty() ? "no longer deprecated" : "deprecated"));
        }
    }

    private static LocalDate sunset(JsonNode contract) {
        try {
            return contract == null || contract.path("sunset").asText("").isBlank() ? null : LocalDate.parse(contract.path("sunset").asText());
        } catch (java.time.format.DateTimeParseException notADay) {
            return null;
        }
    }

    private static String operation(JsonNode api) {
        return api.path("method").asText() + " " + api.path("path").asText();
    }

    // ─── Events ──────────────────────────────────────────────────────────────

    private static void events(JsonNode before, JsonNode after, LocalDate today, List<SystemCatalog.Change> out) {
        var old = eventTopics(before.path("topics"));
        var now = eventTopics(after.path("topics"));
        var oldContracts = contracts(before, "event");
        var newContracts = contracts(after, "event");
        for (var e : old.entrySet()) {
            var event = e.getKey();
            var topic = now.get(event);
            if (topic == null) {
                out.add(gone("event", event, "no longer published (was on " + e.getValue() + ")", oldContracts.get(event), today));
                continue;
            }
            if (!topic.equals(e.getValue())) {
                out.add(change(BREAKING, "event", event, "moved from topic " + e.getValue() + " to " + topic));
            }
            var c0 = oldContracts.get(event);
            var c1 = newContracts.get(event);
            if (c0 != null && c1 != null) {
                life("event", event, c0, c1, out);
                readFields("event", event, "payload", c0.path("response"), c1.path("response"), out);
            }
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

    private static void aggregates(JsonNode before, JsonNode after, LocalDate today, List<SystemCatalog.Change> out) {
        var contracts = contracts(before, "event");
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
            commands(name, was.path("commands"), is.path("commands"), contracts, today, out);
            lifecycle(name, was, is, out);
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

    /** A topic can stay live while a command that used to feed it stops doing so. */
    private static void commands(String aggregate, JsonNode before, JsonNode after, Map<String, JsonNode> contracts, LocalDate today, List<SystemCatalog.Change> out) {
        var old = byName(before, "name");
        var now = byName(after, "name");
        for (var entry : old.entrySet()) {
            var command = entry.getKey();
            var current = now.get(command);
            if (current == null) out.add(change(BREAKING, "aggregate", aggregate, "command " + command + " removed"));
            var emitted = current == null ? List.<String>of() : texts(current.path("emits"));
            for (var event : texts(entry.getValue().path("emits"))) {
                if (!emitted.contains(event)) out.add(gone("event", event,
                        "aggregate " + aggregate + " command " + command + " no longer emits it", contracts.get(event), today));
            }
        }
        now.keySet().stream().filter(c -> !old.containsKey(c))
                .forEach(c -> out.add(change(SAFE, "aggregate", aggregate, "command " + c + " added")));
    }

    private record Route(String command, String from) {
        String label() { return "command " + command + " from " + from; }
    }

    private record Target(String state, String guard) {
        @Override public String toString() { return guard.isEmpty() ? state : state + " when " + guard; }
    }

    /** Guards run in declaration order, but only within one command and source state. */
    private static Map<Route, List<Target>> routes(JsonNode lifecycle) {
        var routes = new LinkedHashMap<Route, List<Target>>();
        for (var transition : lifecycle.path("transitions")) {
            var route = new Route(transition.path("command").asText(), transition.path("from").asText());
            routes.computeIfAbsent(route, ignored -> new ArrayList<>()).add(
                    new Target(transition.path("to").asText(), transition.path("guard").asText("").strip()));
        }
        return routes;
    }

    private static void lifecycle(String aggregate, JsonNode before, JsonNode after, List<SystemCatalog.Change> out) {
        var previous = before.path("lifecycle");
        var current = after.path("lifecycle");
        if (previous.isObject() && current.isObject()) {
            for (var field : List.of("stateField", "initialState")) {
                var was = previous.path(field).asText("");
                var now = current.path(field).asText("");
                if (!was.isEmpty() && !was.equals(now)) {
                    out.add(change(BREAKING, "aggregate", aggregate, field + " changed from " + was
                            + " to " + (now.isEmpty() ? "(unset)" : now)));
                }
            }
        }

        var old = routes(previous);
        var now = routes(current);
        for (var entry : old.entrySet()) {
            var route = entry.getKey();
            var targets = now.get(route);
            if (!entry.getValue().equals(targets)) {
                out.add(change(BREAKING, "aggregate", aggregate, route.label() + " changed from "
                        + entry.getValue() + " to " + (targets == null ? "no transition" : targets)));
            }
        }
        var existing = names(before.path("commands"), "name");
        for (var entry : now.entrySet()) {
            var route = entry.getKey();
            if (old.containsKey(route)) continue;
            // The first transition restricts an existing command to a set of source states.
            // A legacy catalogue that omits transitions gives us no evidence of that change.
            if (previous.isObject() && !previous.has("transitions")) continue;
            var restricted = existing.contains(route.command())
                    && old.keySet().stream().noneMatch(r -> r.command().equals(route.command()));
            out.add(change(restricted ? BREAKING : SAFE, "aggregate", aggregate,
                    route.label() + " now transitions to " + entry.getValue()));
        }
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
