package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogDiff;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What a change touches, drawn: the services that change, in the colour of the worst of it, who is
 * affected, and the arrows between services that are new or gone. The rest of the system is left out.
 * It is Mermaid, which GitHub and GitLab draw in a file, a pull request or a comment.
 */
final class ChangeDiagram {

    /** Past this, nobody reads it: the tables below say the same. */
    private static final int MOST_ARROWS = 60;

    private record Arrow(String from, String to, String kind) {}

    private final JsonNode released;
    private final JsonNode current;
    private final Map<String, String> ids = new LinkedHashMap<>();
    private final Map<String, String> kinds = new TreeMap<>();
    private final Map<String, Map<String, Integer>> levels = new TreeMap<>();
    /** Who breaks, on whom, and because of what. */
    private final Map<Arrow, Set<String>> broken = new LinkedHashMap<>();

    private ChangeDiagram(JsonNode released, JsonNode current) {
        this.released = released;
        this.current = current;
    }

    /** Empty when there is nothing to draw. */
    static String of(JsonNode released, JsonNode current, List<Changes.Item> items) {
        return new ChangeDiagram(released, current).draw(items);
    }

    private String draw(List<Changes.Item> items) {
        for (var item : items) {
            var change = item.change();
            for (var service : servicesOf(change)) {
                levels.computeIfAbsent(service, s -> new TreeMap<>()).merge(change.level(), 1, Integer::sum);
                if (CatalogDiff.SAFE.equals(change.level())) continue;
                for (var dependent : Changes.dependents(change, released, current)) {
                    if (!dependent.equals(service)) broken.computeIfAbsent(new Arrow(dependent, service, ""), a -> new LinkedHashSet<>()).add(shortName(change, service));
                }
            }
        }
        var before = arrows(released);
        var after = arrows(current);
        var added = after.stream().filter(a -> !before.contains(a)).toList();
        var gone = before.stream().filter(a -> !after.contains(a)).toList();
        if (levels.isEmpty() && added.isEmpty() && gone.isEmpty()) return "";
        if (broken.size() + added.size() + gone.size() > MOST_ARROWS) return "_Too many changes at once to draw: see the tables._\n";

        var md = new StringBuilder("```mermaid\nflowchart LR\n");
        var lines = new ArrayList<String>();
        broken.forEach((a, why) -> lines.add(node(a.from()) + " -->|\"" + label(why.size() > 3 ? why.size() + " breaking changes" : String.join(", ", why)) + "\"| " + node(a.to())));
        added.forEach(a -> lines.add(node(a.from()) + " ==>|\"new: " + label(a.kind()) + "\"| " + node(a.to())));
        gone.forEach(a -> lines.add(node(a.from()) + " -.->|\"gone: " + label(a.kind()) + "\"| " + node(a.to())));
        levels.keySet().forEach(this::node);
        ids.forEach((name, id) -> md.append("    ").append(shape(name, id)).append(":::").append(style(name)).append('\n'));
        lines.forEach(l -> md.append("    ").append(l).append('\n'));
        if (!broken.isEmpty()) {
            md.append("    linkStyle ").append(String.join(",", java.util.stream.IntStream.range(0, broken.size()).mapToObj(String::valueOf).toList()))
                    .append(" stroke:#c62828,stroke-width:2px\n");
        }
        return md.append("""
                    classDef breaking fill:#ffcdd2,stroke:#c62828,color:#000
                    classDef data fill:#ffe0b2,stroke:#ef6c00,color:#000
                    classDef safe fill:#c8e6c9,stroke:#2e7d32,color:#000
                    classDef gone fill:#eeeeee,stroke:#c62828,color:#000,stroke-dasharray:5 5
                    classDef same fill:#ffffff,stroke:#757575,color:#000
                ```

                Red breaks somebody, orange needs a value for existing data, green is safe, a dashed box is gone. \
                What does not change and is not affected is not here.
                """).toString();
    }

    /** Where a change happens: the service, or the ones that publish the event. */
    private Set<String> servicesOf(SystemCatalog.Change change) {
        var out = new LinkedHashSet<String>();
        for (var catalog : List.of(current, released)) {
            switch (change.area()) {
                case "service" -> out.add(change.element());
                case "api" -> names(catalog, "services").stream().filter(s -> change.element().startsWith(s + " "))
                        .max(java.util.Comparator.comparingInt(String::length)).ifPresent(out::add);
                case "aggregate" -> catalog.path("aggregates").forEach(a -> {
                    if (change.element().equals(a.path("name").asText()) && !a.path("service").asText("").isBlank()) out.add(a.path("service").asText());
                });
                case "event" -> catalog.path("topics").forEach(t -> {
                    if (change.element().equals(t.path("event").asText())) t.path("producers").forEach(p -> out.add(p.asText()));
                });
                default -> { }
            }
            // where it is now; what is gone, where it was
            if (!out.isEmpty()) return out;
        }
        return out;
    }

    private static String shortName(SystemCatalog.Change change, String service) {
        return change.element().startsWith(service + " ") ? change.element().substring(service.length() + 1) : change.element();
    }

    private Set<Arrow> arrows(JsonNode catalog) {
        var out = new LinkedHashSet<Arrow>();
        catalog.path("dependencies").forEach(d -> {
            var arrow = new Arrow(d.path("from").asText(), d.path("to").asText(), d.path("kind").asText());
            // the context map is about models, not about who runs against whom
            if (arrow.kind().equals("context-map") || arrow.from().equals(arrow.to())) return;
            out.add(arrow);
            kinds.putIfAbsent(arrow.from(), d.path("fromKind").asText());
            kinds.putIfAbsent(arrow.to(), d.path("toKind").asText());
        });
        return out;
    }

    private String node(String name) {
        return ids.computeIfAbsent(name, n -> "n" + ids.size());
    }

    private String shape(String name, String id) {
        var counts = levels.getOrDefault(name, Map.of());
        var told = new ArrayList<String>();
        if (counts.containsKey(CatalogDiff.BREAKING)) told.add(counts.get(CatalogDiff.BREAKING) + " breaking");
        if (counts.containsKey(CatalogDiff.NEEDS_DEFAULT)) told.add(counts.get(CatalogDiff.NEEDS_DEFAULT) + " for existing data");
        if (counts.containsKey(CatalogDiff.SAFE)) told.add(counts.get(CatalogDiff.SAFE) + " safe");
        var text = "\"" + label(name) + (told.isEmpty() ? "" : "<br/>" + String.join(", ", told)) + "\"";
        return switch (kinds.getOrDefault(name, "service")) {
            case "workflow" -> id + "{{" + text + "}}";
            case "external-system" -> id + "[/" + text + "/]";
            default -> id + "[" + text + "]";
        };
    }

    private String style(String name) {
        if (names(released, "services").contains(name) && !names(current, "services").contains(name)) return "gone";
        var counts = levels.getOrDefault(name, Map.of());
        return counts.containsKey(CatalogDiff.BREAKING) ? "breaking" : counts.containsKey(CatalogDiff.NEEDS_DEFAULT) ? "data"
                : counts.containsKey(CatalogDiff.SAFE) ? "safe" : "same";
    }

    private static Set<String> names(JsonNode catalog, String of) {
        var out = new LinkedHashSet<String>();
        catalog.path(of).forEach(n -> out.add(n.path("name").asText()));
        return out;
    }

    /** What a person wrote is text, whatever it looks like. */
    private static String label(String text) {
        return text.replace("#", "#35;").replace("&", "#38;").replace("\"", "#quot;").replace("<", "#lt;").replace(">", "#gt;").replace("`", "#96;").replaceAll("\\s+", " ");
    }
}
