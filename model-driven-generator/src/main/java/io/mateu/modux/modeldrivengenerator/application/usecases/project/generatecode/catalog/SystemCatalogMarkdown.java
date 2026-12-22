package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The two projections of a {@link SystemCatalog}: the keys it adds to {@code docs/catalog.json}
 * (for tools — the existing {@code project}, {@code apis} and {@code topics} stay as they are) and
 * the sections it adds to {@code docs/catalog.md} (for people: tables, a state diagram per
 * aggregate with a lifecycle and the dependency graph, in Mermaid).
 */
public final class SystemCatalogMarkdown {

    private static final ObjectMapper JSON = new ObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private SystemCatalogMarkdown() {
    }

    /** The catalogue's keys for {@code catalog.json}, in order: catalogVersion, services, aggregates, workflows, dependencies. */
    public static Map<String, Object> json(SystemCatalog catalog) {
        var map = new LinkedHashMap<String, Object>();
        map.put("catalogVersion", SystemCatalog.VERSION);
        Map<String, Object> tree = JSON.convertValue(catalog, new TypeReference<LinkedHashMap<String, Object>>() {});
        tree.remove("project");
        map.putAll(tree);
        return map;
    }

    /** {@code catalog.json}: the APIs/topics of {@link EventCatalog#json} plus the catalogue's keys. */
    public static Map<String, Object> json(EventCatalog.Inventory inventory, SystemCatalog catalog) {
        var map = new LinkedHashMap<String, Object>(EventCatalog.json(inventory));
        map.putAll(json(catalog));
        return map;
    }

    /** The catalogue's sections for {@code catalog.md}: services, aggregates, workflows and dependencies. */
    public static String markdown(SystemCatalog catalog) {
        var md = new StringBuilder();
        services(catalog, md);
        aggregates(catalog, md);
        workflows(catalog, md);
        dependencies(catalog, md);
        return md.toString();
    }

    private static void services(SystemCatalog catalog, StringBuilder md) {
        md.append("## Services\n\n");
        if (catalog.services().isEmpty()) {
            md.append("None.\n\n");
            return;
        }
        md.append("| Service | Owner | Bounded contexts | Description |\n|---|---|---|---|\n");
        for (var s : catalog.services()) {
            md.append("| ").append(cell(s.name())).append(" | ").append(cell(s.owner() == null ? "—" : s.owner()))
                    .append(" | ").append(cell(s.boundedContexts().stream()
                            .map(bc -> bc.subdomainType() == null ? bc.name() : bc.name() + " (" + bc.subdomainType().toLowerCase() + ")")
                            .collect(Collectors.joining(", "))))
                    .append(" | ").append(cell(s.description())).append(" |\n");
        }
        md.append('\n');
    }

    private static void aggregates(SystemCatalog catalog, StringBuilder md) {
        md.append("## Aggregates\n\n");
        if (catalog.aggregates().isEmpty()) {
            md.append("None.\n\n");
            return;
        }
        md.append("| Aggregate | Service | Context | Invariants | States | Commands | Events |\n|---|---|---|---|---|---|---|\n");
        for (var a : catalog.aggregates()) {
            md.append("| [").append(a.name()).append("](#").append(anchor(a.name())).append(") | ")
                    .append(cell(a.service())).append(" | ").append(cell(a.boundedContext())).append(" | ")
                    .append(a.invariants().size()).append(" | ")
                    .append(a.lifecycle() == null ? "—" : String.valueOf(a.lifecycle().states().size())).append(" | ")
                    .append(a.commands().size()).append(" | ").append(cell(String.join(", ", a.events()))).append(" |\n");
        }
        md.append('\n');
        for (var a : catalog.aggregates()) aggregate(a, md);
    }

    private static void aggregate(SystemCatalog.Aggregate a, StringBuilder md) {
        md.append("### ").append(a.name()).append("\n\n");
        md.append("Service `").append(a.service()).append("`, context `").append(a.boundedContext()).append('`');
        if (a.persistence() != null) md.append(", persistence `").append(a.persistence()).append('`');
        md.append(".");
        if (a.description() != null) md.append(' ').append(a.description().strip());
        md.append("\n\n");

        if (!a.fields().isEmpty()) {
            md.append("| Field | Type | Required | Data class |\n|---|---|---|---|\n");
            for (var f : a.fields()) {
                md.append("| ").append(f.identifier() ? "**" + f.name() + "** (id)" : f.name()).append(" | `")
                        .append(f.type()).append(f.collection() && !"array".equals(f.type()) ? "[]" : "").append("` | ")
                        .append(f.required() ? "yes" : "").append(" | ")
                        .append(f.classification() == null ? "" : f.classification()).append(" |\n");
            }
            md.append('\n');
        }

        if (!a.invariants().isEmpty()) {
            md.append("**Invariants**\n\n");
            for (var inv : a.invariants()) {
                md.append("- **").append(inv.name()).append("**");
                if (inv.entity() != null) md.append(" (entity ").append(inv.entity()).append(')');
                var conditions = inv.conditions().stream().map(SystemCatalogMarkdown::condition).toList();
                if (conditions.size() == 1) md.append(": ").append(conditions.get(0)).append('\n');
                else {
                    md.append('\n');
                    conditions.forEach(c -> md.append("  - ").append(c).append('\n'));
                }
            }
            md.append('\n');
        }

        if (a.lifecycle() != null && !a.lifecycle().states().isEmpty()) {
            var lc = a.lifecycle();
            md.append("**Lifecycle** (`").append(lc.stateField()).append("`)\n\n```mermaid\nstateDiagram-v2\n");
            if (lc.initialState() != null) md.append("    [*] --> ").append(node(lc.initialState())).append('\n');
            for (var t : lc.transitions()) {
                md.append("    ").append(node(t.from())).append(" --> ").append(node(t.to()));
                if (t.command() != null) md.append(" : ").append(t.command()).append(t.guard() == null ? "" : " [guard]");
                md.append('\n');
            }
            md.append("```\n\n");
        }

        if (!a.commands().isEmpty()) {
            md.append("**Commands**\n\n| Command | Type | Input | Moves | Emits |\n|---|---|---|---|---|\n");
            for (var c : a.commands()) {
                var moves = a.lifecycle() == null ? "" : a.lifecycle().transitions().stream()
                        .filter(t -> c.name().equals(t.command()))
                        .map(t -> t.from() + " → " + t.to()).collect(Collectors.joining(", "));
                md.append("| ").append(c.name()).append(" | ").append(cell(c.type())).append(" | ")
                        .append(cell(c.input())).append(" | ").append(cell(moves)).append(" | ")
                        .append(cell(String.join(", ", c.emits()))).append(" |\n");
            }
            md.append('\n');
        }
    }

    private static String condition(SystemCatalog.Condition c) {
        var text = c.expression() != null ? "`" + c.expression().replace("`", "'") + "`"
                : c.description() != null ? c.description() : "(custom)";
        if (c.message() != null) text += " — " + c.message();
        else if (c.expression() != null && c.description() != null) text += " — " + c.description();
        return text;
    }

    private static void workflows(SystemCatalog catalog, StringBuilder md) {
        if (catalog.workflows().isEmpty()) return;
        md.append("## Workflows\n\n| Workflow | Started by | Runs |\n|---|---|---|\n");
        for (var w : catalog.workflows()) {
            var trigger = w.triggerEvent() != null ? "event " + w.triggerEvent()
                    : w.triggerUseCase() != null ? "use case " + w.triggerUseCase() : "—";
            md.append("| ").append(w.name()).append(" | ").append(cell(trigger)).append(" | ")
                    .append(cell(String.join(" → ", w.useCases()))).append(" |\n");
        }
        md.append('\n');
    }

    private static void dependencies(SystemCatalog catalog, StringBuilder md) {
        md.append("## Dependencies\n\n");
        if (catalog.dependencies().isEmpty()) {
            md.append("None: no service calls, consumes or is orchestrated by another.\n");
            return;
        }
        md.append("Who depends on whom (an arrow goes from the dependent to what it depends on).\n\n");
        md.append("```mermaid\nflowchart LR\n");
        var declared = new LinkedHashMap<String, String>();
        for (var d : catalog.dependencies()) {
            declared.putIfAbsent(d.fromKind() + ":" + d.from(), shape(d.fromKind(), d.from()));
            declared.putIfAbsent(d.toKind() + ":" + d.to(), shape(d.toKind(), d.to()));
        }
        declared.forEach((key, shape) -> md.append("    ").append(shape).append('\n'));
        var drawn = new java.util.HashSet<String>();
        for (var d : catalog.dependencies()) {
            // one arrow per pair and kind; the table below lists every use case it goes through
            if (!drawn.add(d.fromKind() + ":" + d.from() + "|" + d.kind() + "|" + d.toKind() + ":" + d.to())) continue;
            md.append("    ").append(node(d.fromKind() + "_" + d.from()))
                    .append(d.kind().equals("consumes") || d.kind().equals("triggered-by") ? " -.->" : " -->")
                    .append("|").append(d.kind()).append("| ").append(node(d.toKind() + "_" + d.to())).append('\n');
        }
        md.append("```\n\n| From | Kind | To | Via |\n|---|---|---|---|\n");
        for (var d : catalog.dependencies()) {
            md.append("| ").append(d.from()).append(" (").append(d.fromKind()).append(") | ").append(d.kind())
                    .append(" | ").append(d.to()).append(" (").append(d.toKind()).append(") | ")
                    .append(cell(d.via())).append(" |\n");
        }
    }

    private static String shape(String kind, String name) {
        var id = node(kind + "_" + name);
        var label = name.replace("\"", "'");
        return switch (kind) {
            case "workflow" -> id + "{{\"" + label + "\"}}";
            case "external-system" -> id + "[/\"" + label + "\"/]";
            case "bounded-context" -> id + "(\"" + label + "\")";
            default -> id + "[\"" + label + "\"]";
        };
    }

    /** A Mermaid-safe identifier. */
    private static String node(String name) {
        return name == null ? "unknown" : name.replaceAll("[^A-Za-z0-9_]", "_");
    }

    private static String anchor(String heading) {
        return heading.toLowerCase().replaceAll("[^a-z0-9 -]", "").replace(' ', '-');
    }

    private static String cell(String s) {
        return s == null || s.isBlank() ? "" : s.replace("|", "\\|").replace("\n", " ");
    }
}
