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
        // v2: listed only when the system has them, so a small system keeps a short menu
        for (var t : List.of(workflowSteps(catalog), readModels(catalog), queryServices(catalog),
                externalSystems(catalog), gatewayOperations(catalog), mappings(catalog), codeTables(catalog),
                enums(catalog), lookups(catalog), personalData(catalog), contracts(catalog), changes(catalog),
                scorecards(catalog), findings(catalog))) {
            if (!t.rows().isEmpty()) tables.add(t);
        }
        tables.add(dependencies(catalog));
        tables.add(search(tables));
        return tables;
    }

    private static Table workflowSteps(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var w : catalog.workflows()) {
            for (var st : w.steps()) {
                rows.add(row(w.name(), st.name(), st.type(), st.useCase(), st.compensation(), st.role(), st.agent(),
                        String.join(", ", st.dependsOn())));
            }
        }
        return table("workflowSteps", "Workflow steps", rows, "workflow:Workflow", "step:Step", "type:Type",
                "useCase:Use case", "compensation:Compensation", "role:Role", "agent:Agent", "after:After");
    }

    private static Table readModels(SystemCatalog catalog) {
        var rows = catalog.readModels().stream().map(r -> row(r.name(), r.service(), r.boundedContext(), r.storage(),
                r.consistency(), r.aggregate(),
                r.projections().stream().map(p -> p.name() + " ← " + p.source()
                        + (p.from().isEmpty() ? "" : " " + String.join(", ", p.from()))).collect(Collectors.joining("; ")),
                r.description())).toList();
        return table("readModels", "Read models", rows, "readModel:Read model", "service:Service",
                "boundedContext:Context", "storage:Storage", "consistency:Consistency", "aggregate:View of",
                "fedBy:Fed by", "description:Description");
    }

    private static Table queryServices(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var q : catalog.queryServices()) {
            if (q.operations().isEmpty()) rows.add(row(q.name(), q.service(), q.boundedContext(), null, null, null, null));
            for (var o : q.operations()) {
                rows.add(row(q.name(), q.service(), q.boundedContext(), o.name(), o.cardinality(), o.input(), o.output()));
            }
        }
        return table("queryServices", "Query services", rows, "queryService:Query service", "service:Service",
                "boundedContext:Context", "operation:Operation", "cardinality:Cardinality", "input:Input", "output:Output");
    }

    private static Table externalSystems(SystemCatalog catalog) {
        var rows = catalog.externalSystems().stream().map(x -> row(x.name(), x.owner(), x.protocol(), x.direction(),
                x.gateway(), x.auth(), x.testDouble(),
                x.acls().stream().map(a -> a.boundedContext() + " (" + a.service() + ")").collect(Collectors.joining(", ")),
                String.join(", ", x.usedBy()), x.description())).toList();
        return table("externalSystems", "External systems", rows, "system:System", "owner:Owner", "protocol:Protocol",
                "direction:Direction", "gateway:Gateway", "auth:Auth", "testDouble:Test double", "acls:ACLs",
                "usedBy:Used by", "description:Description");
    }

    private static Table gatewayOperations(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var x : catalog.externalSystems()) {
            for (var o : x.operations()) {
                rows.add(row(x.name(), x.gateway(), o.name(), o.method(), o.path(), o.input(), o.output(),
                        o.timeoutMs() == null ? null : o.timeoutMs() + " ms",
                        o.retries() == null ? null : String.valueOf(o.retries())));
            }
        }
        return table("gatewayOperations", "Gateway operations", rows, "system:System", "gateway:Gateway",
                "operation:Operation", "method:Method", "path:Path", "input:Input", "output:Output",
                "timeout:Timeout", "retries:Retries");
    }

    private static Table mappings(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var m : catalog.mappings()) {
            var head = m.source() + " → " + m.target();
            if (m.rules().isEmpty()) rows.add(row(m.name(), head, null, null, null, null, String.join(", ", m.externalSystems())));
            for (var r : m.rules()) {
                rows.add(row(m.name(), head, r.source(), r.target(), r.transform(), r.argument(),
                        String.join(", ", m.externalSystems())));
            }
        }
        return table("mappings", "Mappings", rows, "mapping:Mapping", "models:Models", "from:From field",
                "to:To field", "transform:Transform", "argument:Argument", "externalSystems:External systems");
    }

    private static Table codeTables(SystemCatalog catalog) {
        var rows = catalog.codeTables().stream().map(t -> row(t.name(), t.title(), t.service(), t.boundedContext(),
                t.scoped() ? "yes" : null, String.join(", ", t.columns()), t.description())).toList();
        return table("codeTables", "Code tables", rows, "codeTable:Code table", "title:Title", "service:Service",
                "boundedContext:Context", "scoped:Per scope", "columns:Extra columns", "description:Description");
    }

    private static Table enums(SystemCatalog catalog) {
        var rows = catalog.enums().stream().map(e -> row(e.name(), String.join(", ", e.values()),
                String.join(", ", e.usedBy()))).toList();
        return table("enums", "Enumerations", rows, "enumeration:Enumeration", "values:Values", "usedBy:Used by");
    }

    private static Table lookups(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var l : catalog.lookups()) {
            var systems = String.join(", ", l.externalSystems());
            for (var e : l.entries()) {
                rows.add(row(l.mapping(), l.source() + " → " + l.target(), e.from(), e.to(), systems));
            }
            rows.add(row(l.mapping(), l.source() + " → " + l.target(), "(any other)",
                    l.fallback() != null ? l.fallback() : "error: no equivalent", systems));
        }
        return table("lookups", "Code translations", rows, "mapping:Mapping", "fields:Fields", "code:Code",
                "translatesTo:Translates to", "externalSystems:External systems");
    }

    private static Table contracts(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var c : catalog.contracts()) {
            var where = "event".equals(c.kind()) ? c.topic() : null;
            for (var f : c.request()) rows.add(row(c.kind(), c.name(), "request", f.name(), f.type(), f.required() ? "yes" : null, where));
            for (var f : c.response()) rows.add(row(c.kind(), c.name(), "event".equals(c.kind()) ? "payload" : "response",
                    f.name(), f.type(), f.required() ? "yes" : null, where));
        }
        return table("contracts", "Contracts", rows, "kind:Kind", "contract:API or event", "part:Part", "field:Field",
                "type:Type", "required:Required", "topic:Topic");
    }

    private static Table changes(SystemCatalog catalog) {
        var log = catalog.changeLog();
        var rows = log == null ? List.<List<String>>of() : log.changes().stream()
                .map(c -> row(c.level(), c.area(), c.element(), c.change(), log.baseline())).toList();
        return table("changes", "Changes", rows, "level:Level", "area:Area", "element:Element", "change:Change",
                "since:Since");
    }

    private static Table scorecards(SystemCatalog catalog) {
        var rows = catalog.scorecards().stream().map(s -> row(s.service(), String.valueOf(s.score()),
                String.valueOf(s.errors()), String.valueOf(s.warnings()), String.valueOf(s.infos()),
                s.owner() != null ? s.owner() : "none", s.apisWithRoles(), s.eventsVersioned(),
                s.aggregatesWithInvariants(), s.personalDataAnonymized(),
                s.rules().stream().map(r -> r.rule() + " ×" + r.count()).collect(Collectors.joining(", ")))).toList();
        return table("scorecards", "Scorecards", rows, "service:Service", "score:Score", "errors:Errors",
                "warnings:Warnings", "advice:Advice", "owner:Owner", "apisWithRoles:APIs with roles",
                "eventsVersioned:Versioned events", "aggregatesWithInvariants:Aggregates with invariants",
                "personalDataAnonymized:Personal data anonymized", "rules:Rules");
    }

    private static Table findings(SystemCatalog catalog) {
        var rows = new ArrayList<List<String>>();
        for (var s : catalog.scorecards()) {
            for (var f : s.findings()) rows.add(row(s.service(), f.severity(), f.rule(), f.element(), f.message()));
        }
        return table("findings", "Lint findings", rows, "service:Service", "severity:Severity", "rule:Rule",
                "element:Element", "message:Message");
    }

    private static Table personalData(SystemCatalog catalog) {
        var rows = catalog.personalData().stream().map(p -> row(p.classification(), p.kind(), p.element(), p.service(),
                p.field(), p.anonymization())).toList();
        return table("personalData", "Personal data", rows, "classification:Class", "kind:Where", "element:Element",
                "service:Service", "field:Field", "anonymization:Anonymization");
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
                a.title() != null && !a.title().isBlank() ? a.title() : a.useCase(), EventCatalog.versionOf(inventory, a),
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
                var part = Map.of("fields", 1, "invariants", 2, "commands", 1, "transitions", 3,
                        "workflowSteps", 1, "gatewayOperations", 2, "queryServices", 3, "contracts", 3).get(t.id());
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
