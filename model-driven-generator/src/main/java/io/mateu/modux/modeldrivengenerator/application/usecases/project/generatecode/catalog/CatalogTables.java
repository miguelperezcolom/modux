package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The catalogue flattened into tables, one per listing of the generated catalogue app: what a row
 * shows is decided here, in the generator (and tested here), so the app only reads rows. Each
 * table travels as a tab-separated resource ({@link #tsv}) — no JSON library needed at runtime.
 */
public final class CatalogTables {

    /** A column: its Java name (a field of the listing's row) and its label. */
    public record Column(String name, String label) {}

    /** A listing: its class name, title, columns and rows (one cell per column). */
    public record Table(String id, String className, String title, List<Column> columns, List<List<String>> rows) {}

    private CatalogTables() {
    }

    /** Every table of the app, in menu order. */
    public static List<Table> of(EventCatalog.Inventory inventory, SystemCatalog catalog) {
        var tables = new ArrayList<Table>();
        tables.add(services(catalog));
        tables.add(apis(inventory));
        tables.add(events(inventory));
        tables.add(aggregates(catalog));
        tables.add(fields(catalog));
        tables.add(invariants(catalog));
        tables.add(commands(catalog));
        tables.add(transitions(catalog));
        tables.add(workflows(catalog));
        tables.add(dependencies(catalog));
        tables.add(search(tables));
        return tables;
    }

    private static Table services(SystemCatalog catalog) {
        var rows = catalog.services().stream().map(s -> row(s.name(), s.owner(),
                s.boundedContexts().stream().map(SystemCatalog.BoundedContext::name).collect(Collectors.joining(", ")),
                s.port() == null ? null : String.valueOf(s.port()), s.description())).toList();
        return table("services", "Services", rows, "service:Service", "owner:Owner", "boundedContexts:Bounded contexts",
                "port:Port", "description:Description");
    }

    private static Table apis(EventCatalog.Inventory inventory) {
        var rows = inventory.apis().stream().map(a -> row(a.service(), a.method(), a.path(),
                a.title() != null && !a.title().isBlank() ? a.title() : a.useCase(), a.version(),
                a.roles() == null ? null : String.join(", ", a.roles()))).toList();
        return table("apis", "APIs", rows, "service:Service", "method:Method", "path:Path", "useCase:Use case",
                "version:Version", "roles:Roles");
    }

    @SuppressWarnings("unchecked")
    private static Table events(EventCatalog.Inventory inventory) {
        var topics = (Map<String, Map<String, Object>>) EventCatalog.json(inventory).get("topics");
        var rows = new ArrayList<List<String>>();
        topics.forEach((topic, t) -> rows.add(row(topic, (String) t.get("event"),
                join(t.get("producers"), "(outside the system)"), join(t.get("consumers"), null))));
        return table("events", "Events", rows, "topic:Topic", "event:Event", "publishedBy:Published by",
                "consumedBy:Consumed by");
    }

    private static Table aggregates(SystemCatalog catalog) {
        var rows = catalog.aggregates().stream().map(a -> row(a.name(), a.service(), a.boundedContext(),
                a.persistence(), String.valueOf(a.invariants().size()),
                a.lifecycle() == null ? null : String.join(", ", a.lifecycle().states()),
                a.commands().stream().map(SystemCatalog.Command::name).collect(Collectors.joining(", ")),
                String.join(", ", a.events()), a.description())).toList();
        return table("aggregates", "Aggregates", rows, "aggregate:Aggregate", "service:Service",
                "boundedContext:Context", "persistence:Persistence", "invariants:Invariants", "states:States",
                "commands:Commands", "events:Events", "description:Description");
    }

    private static Table fields(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var a : catalog.aggregates()) {
            for (var f : a.fields()) {
                rows.add(row(a.name(), f.name(), f.type() + (f.collection() && !"array".equals(f.type()) ? "[]" : ""),
                        f.required() ? "yes" : null, f.identifier() ? "yes" : null, f.classification()));
            }
        }
        return table("fields", "Fields", rows, "aggregate:Aggregate", "field:Field", "type:Type",
                "required:Required", "identifier:Identifier", "classification:Data class");
    }

    private static Table invariants(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var a : catalog.aggregates()) {
            for (var inv : a.invariants()) {
                if (inv.conditions().isEmpty()) rows.add(row(a.name(), inv.entity(), inv.name(), null, null));
                for (var c : inv.conditions()) {
                    rows.add(row(a.name(), inv.entity(), inv.name(),
                            c.expression() != null ? c.expression() : c.description(), c.message()));
                }
            }
        }
        return table("invariants", "Invariants", rows, "aggregate:Aggregate", "entity:Entity",
                "invariant:Invariant", "condition:Condition", "message:Message");
    }

    private static Table commands(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var a : catalog.aggregates()) {
            for (var c : a.commands()) {
                var moves = a.lifecycle() == null ? null : a.lifecycle().transitions().stream()
                        .filter(t -> c.name().equals(t.command())).map(t -> t.from() + " → " + t.to())
                        .collect(Collectors.joining(", "));
                rows.add(row(a.name(), c.name(), c.type(), c.input(), c.output(), moves, String.join(", ", c.emits()),
                        c.description()));
            }
        }
        return table("commands", "Commands", rows, "aggregate:Aggregate", "command:Command", "type:Type",
                "input:Input", "output:Output", "moves:Moves", "emits:Emits", "description:Description");
    }

    private static Table transitions(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var a : catalog.aggregates()) {
            if (a.lifecycle() == null) continue;
            for (var t : a.lifecycle().transitions()) {
                rows.add(row(a.name(), t.from(), t.to(), t.command(), t.guard(), t.description()));
            }
        }
        return table("transitions", "Lifecycles", rows, "aggregate:Aggregate", "from:From", "to:To",
                "command:Command", "guard:Guard", "description:Description");
    }

    private static Table workflows(SystemCatalog catalog) {
        var rows = catalog.workflows().stream().map(w -> row(w.name(),
                w.triggerEvent() != null ? "event " + w.triggerEvent()
                        : w.triggerUseCase() != null ? "use case " + w.triggerUseCase() : null,
                String.join(" → ", w.useCases()), w.description())).toList();
        return table("workflows", "Workflows", rows, "workflow:Workflow", "startedBy:Started by", "runs:Runs",
                "description:Description");
    }

    private static Table dependencies(SystemCatalog catalog) {
        var rows = catalog.dependencies().stream().map(d -> row(d.from(), d.fromKind(), d.kind(), d.to(), d.toKind(),
                d.via())).toList();
        return table("dependencies", "Dependencies", rows, "from:From", "fromKind:From (kind)", "kind:Kind",
                "to:To", "toKind:To (kind)", "via:Via");
    }

    /** One row per row of every other table: what it is, its name and the rest of it, to search everything at once. */
    private static Table search(List<Table> tables) {
        var rows = new ArrayList<List<String>>();
        for (var t : tables) {
            for (var r : t.rows()) {
                // what belongs to an aggregate is named after it: Pedido.importe, Pedido.Confirmar
                var part = Map.of("fields", 1, "invariants", 2, "commands", 1, "transitions", 3).get(t.id());
                var name = part == null ? r.get(0) : r.get(0) + "." + nz(r.get(part));
                var rest = new ArrayList<String>();
                for (int i = 1; i < r.size(); i++) {
                    if (r.get(i) != null && !r.get(i).isBlank()) rest.add(t.columns().get(i).label() + ": " + r.get(i));
                }
                rows.add(row(t.title(), name, String.join(" · ", rest)));
            }
        }
        return table("search", "Search", rows, "kind:Kind", "name:Name", "detail:Detail");
    }

    /** A table as a resource: one line per row, cells separated by tabs (tabs, newlines and backslashes escaped). */
    public static String tsv(Table table) {
        var out = new StringBuilder();
        for (var row : table.rows()) {
            out.append(row.stream().map(CatalogTables::escape).collect(Collectors.joining("\t"))).append('\n');
        }
        return out.toString();
    }

    /** The table as the template's model: id, className, title, columns. */
    public static Map<String, Object> templateModel(Table table) {
        var map = new LinkedHashMap<String, Object>();
        map.put("id", table.id());
        map.put("className", table.className());
        map.put("title", table.title());
        map.put("columns", table.columns().stream().map(c -> Map.of("name", c.name(), "label", c.label())).toList());
        return map;
    }

    private static String escape(String cell) {
        if (cell == null) return "";
        return cell.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "").replace("\n", "\\n");
    }

    private static Table table(String id, String title, List<List<String>> rows, String... columns) {
        var cols = new ArrayList<Column>();
        for (var c : columns) {
            var i = c.indexOf(':');
            cols.add(new Column(c.substring(0, i), c.substring(i + 1)));
        }
        var className = Character.toUpperCase(id.charAt(0)) + id.substring(1) + "Listing";
        return new Table(id, className, title, cols, rows);
    }

    private static List<String> row(String... cells) {
        var row = new ArrayList<String>(cells.length);
        for (var c : cells) row.add(c == null || c.isBlank() ? null : c);
        return row;
    }

    private static String join(Object values, String none) {
        if (!(values instanceof java.util.Collection<?> c) || c.isEmpty()) return none;
        return c.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
