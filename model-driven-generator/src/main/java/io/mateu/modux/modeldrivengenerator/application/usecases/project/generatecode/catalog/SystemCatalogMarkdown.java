package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.TemplateEscapes;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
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
        readSide(catalog, md);
        integrations(catalog, md);
        codeTables(catalog, md);
        personalData(catalog, md);
        changes(catalog, md);
        scorecards(catalog, md);
        dependencies(catalog, md);
        return md.toString();
    }

    private static void readSide(SystemCatalog catalog, StringBuilder md) {
        if (catalog.readModels().isEmpty() && catalog.queryServices().isEmpty()) return;
        md.append("## Read models and projections\n\n");
        if (!catalog.readModels().isEmpty()) {
            md.append("| Read model | Service | Context | Storage | Consistency | View of | Fed by |\n|---|---|---|---|---|---|---|\n");
            for (var r : catalog.readModels()) {
                md.append("| ").append(cell(r.name())).append(" | ").append(cell(r.service())).append(" | ")
                        .append(cell(r.boundedContext())).append(" | ").append(cell(r.storage())).append(" | ")
                        .append(cell(r.consistency())).append(" | ").append(cell(r.aggregate())).append(" | ")
                        .append(cell(r.projections().stream().map(p -> p.name() + " ← " + p.source()
                                + (p.from().isEmpty() ? "" : " " + String.join(", ", p.from()))
                                + (p.rebuildStrategy() == null ? "" : " (rebuild " + p.rebuildStrategy() + ")"))
                                .collect(Collectors.joining("; ")))).append(" |\n");
            }
            md.append('\n');
        }
        if (!catalog.queryServices().isEmpty()) {
            md.append("| Query service | Service | Operation | Cardinality | Input | Output |\n|---|---|---|---|---|---|\n");
            for (var q : catalog.queryServices()) {
                for (var o : q.operations()) {
                    md.append("| ").append(cell(q.name())).append(" | ").append(cell(q.service())).append(" | ")
                            .append(cell(o.name())).append(" | ").append(cell(o.cardinality())).append(" | ")
                            .append(cell(o.input())).append(" | ").append(cell(o.output())).append(" |\n");
                }
            }
            md.append('\n');
        }
    }

    private static void integrations(SystemCatalog catalog, StringBuilder md) {
        if (catalog.externalSystems().isEmpty() && catalog.mappings().isEmpty()) return;
        md.append("## External systems and ACLs\n\n");
        if (catalog.externalSystems().isEmpty()) md.append("None.\n\n");
        for (var x : catalog.externalSystems()) {
            md.append("### ").append(x.name()).append("\n\n");
            var facts = new ArrayList<String>();
            if (x.owner() != null) facts.add("owner " + x.owner());
            if (x.protocol() != null) facts.add(x.protocol());
            if (x.direction() != null) facts.add(x.direction().toLowerCase());
            if (x.gateway() != null) facts.add("gateway `" + x.gateway() + "`" + (x.auth() == null ? "" : " (" + x.auth() + ")"));
            if (x.testDouble() != null) facts.add("test double `" + x.testDouble() + "`");
            if (!x.usedBy().isEmpty()) facts.add("used by " + String.join(", ", x.usedBy()));
            if (!facts.isEmpty()) md.append(String.join(" · ", facts)).append(".");
            if (x.description() != null) md.append(facts.isEmpty() ? "" : " ").append(x.description().strip());
            md.append("\n\n");
            if (!x.operations().isEmpty()) {
                md.append("| Operation | Request | Input | Output | Timeout | Retries |\n|---|---|---|---|---|---|\n");
                for (var o : x.operations()) {
                    md.append("| ").append(cell(o.name())).append(" | `").append(o.method() == null ? "" : o.method() + " ")
                            .append(o.path() == null ? "" : o.path()).append("` | ").append(cell(o.input())).append(" | ")
                            .append(cell(o.output())).append(" | ").append(o.timeoutMs() == null ? "" : o.timeoutMs() + " ms")
                            .append(" | ").append(o.retries() == null ? "" : String.valueOf(o.retries())).append(" |\n");
                }
                md.append('\n');
            }
            for (var a : x.acls()) {
                md.append("- ACL **").append(a.boundedContext()).append("** (").append(a.service()).append("): ")
                        .append(String.join(", ", a.useCases()));
                if (!a.mappings().isEmpty()) md.append(" — mappings ").append(String.join(", ", a.mappings()));
                md.append('\n');
            }
            if (!x.acls().isEmpty()) md.append('\n');
        }
        if (!catalog.mappings().isEmpty()) {
            md.append("### Mappings\n\n| Mapping | From → to | Rules | Transforms | External systems |\n|---|---|---|---|---|\n");
            for (var m : catalog.mappings()) {
                var transforms = m.rules().stream().map(SystemCatalog.MappingRule::transform).filter(java.util.Objects::nonNull)
                        .distinct().collect(Collectors.joining(", "));
                md.append("| ").append(cell(m.name())).append(" | ").append(cell(m.source())).append(" → ")
                        .append(cell(m.target())).append(" | ").append(m.rules().size()).append(" | ")
                        .append(cell(transforms)).append(" | ").append(cell(String.join(", ", m.externalSystems()))).append(" |\n");
            }
            md.append('\n');
        }
    }

    private static void codeTables(SystemCatalog catalog, StringBuilder md) {
        if (catalog.codeTables().isEmpty() && catalog.enums().isEmpty() && catalog.lookups().isEmpty()) return;
        md.append("## Code tables\n\n");
        if (!catalog.codeTables().isEmpty()) {
            md.append("| Code table | Service | Context | Per scope | Extra columns |\n|---|---|---|---|---|\n");
            for (var t : catalog.codeTables()) {
                md.append("| ").append(cell(t.title() != null ? t.title() + " (" + t.name() + ")" : t.name())).append(" | ")
                        .append(cell(t.service())).append(" | ").append(cell(t.boundedContext())).append(" | ")
                        .append(t.scoped() ? "yes" : "").append(" | ").append(cell(String.join(", ", t.columns()))).append(" |\n");
            }
            md.append('\n');
        }
        if (!catalog.enums().isEmpty()) {
            md.append("| Enumeration | Values | Used by |\n|---|---|---|\n");
            for (var e : catalog.enums()) {
                md.append("| ").append(cell(e.name())).append(" | ").append(cell(String.join(", ", e.values()))).append(" | ")
                        .append(cell(String.join(", ", e.usedBy()))).append(" |\n");
            }
            md.append('\n');
        }
        for (var l : catalog.lookups()) {
            md.append("**").append(l.mapping()).append("**: `").append(l.source()).append("` → `").append(l.target()).append('`');
            if (!l.externalSystems().isEmpty()) md.append(" (").append(String.join(", ", l.externalSystems())).append(')');
            md.append("\n\n| Code | Translates to |\n|---|---|\n");
            l.entries().forEach(e -> md.append("| ").append(cell(e.from())).append(" | ").append(cell(e.to())).append(" |\n"));
            md.append("| *(any other)* | ").append(l.fallback() != null ? cell(l.fallback()) : "error: no equivalent").append(" |\n\n");
        }
    }

    private static void changes(SystemCatalog catalog, StringBuilder md) {
        var log = catalog.changeLog();
        if (log == null) return;
        md.append("## Changes since ").append(log.baseline()).append("\n\n");
        if (log.changes().isEmpty()) {
            md.append("None: what consumers and data depend on is as it was.\n\n");
            return;
        }
        var breaking = log.changes().stream().filter(c -> CatalogDiff.BREAKING.equals(c.level())).count();
        var needsDefault = log.changes().stream().filter(c -> CatalogDiff.NEEDS_DEFAULT.equals(c.level())).count();
        md.append(breaking).append(" breaking, ").append(needsDefault).append(" needing a default, ")
                .append(log.changes().size() - breaking - needsDefault).append(" safe.\n\n")
                .append("| Level | Area | Element | Change |\n|---|---|---|---|\n");
        for (var c : log.changes()) {
            md.append("| ").append(CatalogDiff.BREAKING.equals(c.level()) ? "**BREAKING**" : c.level()).append(" | ")
                    .append(c.area()).append(" | ").append(cell(c.element())).append(" | ").append(cell(c.change())).append(" |\n");
        }
        md.append('\n');
    }

    private static void scorecards(SystemCatalog catalog, StringBuilder md) {
        if (catalog.scorecards().isEmpty()) return;
        md.append("## Scorecards\n\nThe model's lint per service (score: 100 − 10 per error − 3 per warning − 1 per advice) ")
                .append("and coverage (covered/total).\n\n")
                .append("| Service | Score | Errors | Warnings | Advice | Owner | APIs with roles | Versioned events | Aggregates with invariants | Personal data anonymized |\n")
                .append("|---|---|---|---|---|---|---|---|---|---|\n");
        for (var s : catalog.scorecards()) {
            md.append("| ").append(cell(s.service())).append(" | ").append(s.score()).append(" | ").append(s.errors())
                    .append(" | ").append(s.warnings()).append(" | ").append(s.infos()).append(" | ")
                    .append(s.owner() == null ? "**none**" : cell(s.owner())).append(" | ").append(s.apisWithRoles())
                    .append(" | ").append(s.eventsVersioned()).append(" | ").append(s.aggregatesWithInvariants())
                    .append(" | ").append(s.personalDataAnonymized()).append(" |\n");
        }
        md.append('\n');
        for (var s : catalog.scorecards()) {
            if (s.rules().isEmpty()) continue;
            md.append("**").append(s.service()).append("**: ").append(s.rules().stream()
                    .map(r -> "`" + r.rule() + "` ×" + r.count() + " (" + r.severity().toLowerCase() + ")")
                    .collect(Collectors.joining(", "))).append("\n\n");
        }
    }

    private static void personalData(SystemCatalog catalog, StringBuilder md) {
        if (catalog.personalData().isEmpty()) return;
        md.append("## Personal data\n\nWhere fields classified PII or SENSITIVE travel (the catalogue describes them; it never holds data).\n\n")
                .append("| Class | Where | Element | Service | Field | Anonymization |\n|---|---|---|---|---|---|\n");
        for (var p : catalog.personalData()) {
            md.append("| ").append(p.classification()).append(" | ").append(p.kind()).append(" | ").append(cell(p.element()))
                    .append(" | ").append(cell(p.service())).append(" | ").append(cell(p.field())).append(" | ")
                    .append(cell(p.anonymization())).append(" |\n");
        }
        md.append('\n');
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
        if (a.description() != null) md.append(' ').append(TemplateEscapes.markdownText(a.description().strip()));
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
        var text = c.expression() != null ? "`" + c.expression().replace("`", "'").replace("\n", " ").replace("\r", " ") + "`"
                : c.description() != null ? TemplateEscapes.markdownText(c.description()) : "(custom)";
        if (c.message() != null) text += " — " + TemplateEscapes.markdownText(c.message());
        else if (c.expression() != null && c.description() != null) text += " — " + TemplateEscapes.markdownText(c.description());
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
        for (var w : catalog.workflows()) {
            if (w.steps().isEmpty()) continue;
            md.append("**").append(w.name()).append("**\n\n| Step | Type | Use case | Compensation | Role | Agent | After |\n|---|---|---|---|---|---|---|\n");
            for (var st : w.steps()) {
                md.append("| ").append(cell(st.name())).append(" | ").append(cell(st.type())).append(" | ")
                        .append(cell(st.useCase())).append(" | ").append(cell(st.compensation())).append(" | ")
                        .append(cell(st.role())).append(" | ").append(cell(st.agent())).append(" | ")
                        .append(cell(String.join(", ", st.dependsOn()))).append(" |\n");
            }
            md.append('\n');
        }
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
        return s == null || s.isBlank() ? "" : TemplateEscapes.markdownText(s);
    }
}
