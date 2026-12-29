package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelSnapshot;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.RequirementState;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ArchimateRelationEntity;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.ExternalSystemDirection;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.HlaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RoleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ViewDocument;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowStepEntity;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability.text;

/**
 * The architecture document of the whole system, in the twelve chapters of arc42. The template is
 * written once and belongs to whoever writes it: their words, and a mark where the model speaks. The
 * document is written every time, and nobody edits it.
 *
 * <p>What the model has nothing for says so, and what to fill in: a gap is seen, not hidden.
 */
final class Arc42Document {

    private static final Pattern MARK = Pattern.compile("\\{\\{\\s*(modux|view):\\s*([^}]*?)\\s*}}");

    private final Collection<Object> elements;
    private final ModelSnapshot model;
    private final Traceability trace;
    private final boolean es;
    private final HlaDocument views;
    private final Path project;
    private final Path folder;
    private final Map<String, Part> parts = new LinkedHashMap<>();

    /** What the model says, and what to do when it says nothing. */
    private record Part(java.util.function.Supplier<String> says, String missing) { }

    /**
     * {@code project}: where the views are named from; {@code folder}: where the document goes;
     * {@code planned} and {@code deprecated}: those lists, already written.
     */
    Arc42Document(Collection<Object> elements, ModelSnapshot model, Traceability trace, boolean es, Path project, Path folder,
                  String planned, String deprecated, String architecture) {
        this.elements = elements;
        this.model = model;
        this.trace = trace;
        this.es = es;
        this.project = project;
        this.folder = folder;
        views = new HlaDocument(trace, model, es);
        part("goals", this::goals, "`objective` del proyecto", "the project's `objective`");
        part("requirements", this::requirements, "análisis funcionales y requisitos", "functional analyses and requirements");
        part("quality-goals", this::qualityGoals, "requisitos no funcionales (`kind: NON_FUNCTIONAL`)", "non-functional requirements (`kind: NON_FUNCTIONAL`)");
        part("stakeholders", this::stakeholders, "roles, o `stakeholders` en un HLA", "roles, or `stakeholders` in an HLA");
        part("constraints", this::constraints, "servicios, o `constraints` en un HLA", "services, or `constraints` in an HLA");
        part("context", this::context, "roles, sistemas y sistemas externos", "roles, systems and external systems");
        part("strategy", () -> designs(HlaEntity::summary, HlaEntity::target), "`summary` y `target` en un HLA", "`summary` and `target` in an HLA");
        part("building-blocks", () -> model.boundedContexts().isEmpty() ? "" : drawn(architecture, ArchitectureDocument.CONTAINERS) + derived("building-blocks"), "contextos", "bounded contexts");
        part("contracts", () -> derived("contracts"), "APIs, aplicaciones o casos de uso publicados", "APIs, applications or published use cases");
        part("runtime", this::runtime, "workflows, o `runtimeNotes` en un HLA", "workflows, or `runtimeNotes` in an HLA");
        part("deployment", () -> drawn(architecture, ArchitectureDocument.ENVIRONMENTS) + derived("deployment"), "entornos en `deployments`", "environments in `deployments`");
        part("crosscutting", () -> derived("crosscutting"), "idempotencia, datos personales, auditoría, políticas de acceso…", "idempotency, personal data, audit, access policies…");
        part("lifecycles", () -> derived("lifecycles"), "`lifecycle` en un agregado", "`lifecycle` in an aggregate");
        part("decisions", () -> model.decisions().isEmpty() ? "" : derived("decisions"), "decisiones (`decisions`)", "decisions (`decisions`)");
        part("quality", this::quality, "requisitos no funcionales, con su `criterion`", "non-functional requirements, with their `criterion`");
        part("risks", this::risks, "`risks` en un HLA, o decisiones propuestas", "`risks` in an HLA, or proposed decisions");
        part("deprecated", () -> deprecated, null, null);
        part("planned", () -> planned, null, null);
        part("glossary", this::glossary, "`description` en los elementos del dominio", "`description` in the elements of the domain");
    }

    private void part(String name, java.util.function.Supplier<String> says, String spanish, String english) {
        parts.put(name, new Part(says, spanish == null ? null : t(spanish, english)));
    }

    /** The template with each mark told by the model. A mark that says nothing known is an error: it would be read as text. */
    String render(String template) {
        var unknown = MARK.matcher(template).results().filter(m -> "modux".equals(m.group(1)) && !parts.containsKey(m.group(2)))
                .map(java.util.regex.MatchResult::group).distinct().toList();
        if (!unknown.isEmpty()) throw new IllegalArgumentException("The template has marks modux does not know: " + String.join(", ", unknown)
                + ". It knows " + parts.keySet().stream().map(n -> "{{modux:" + n + "}}").collect(Collectors.joining(", ")) + " and {{view:<file of a view>}}");
        return MARK.matcher(template).replaceAll(m -> Matcher.quoteReplacement(("view".equals(m.group(1)) ? view(m.group(2)) : told(m.group(2))).strip()))
                .replaceAll("\n{3,}", "\n\n").stripTrailing() + "\n";
    }

    private String told(String name) {
        var part = parts.get(name);
        var says = part.says().get();
        if (!blank(says)) return says;
        return "_" + (part.missing() == null ? t("Nada, por ahora.", "Nothing, for now.")
                : t("El modelo todavía no lo dice. Sale de: ", "The model does not say it yet. It comes from: ") + part.missing() + ".") + "_";
    }

    private String view(String file) {
        var view = ViewDocument.read(project, file).orElse(null);
        if (view == null) return "**" + t("Esta vista no está en el proyecto", "This view is not in the project") + "**: `" + file.replace("`", "") + "`";
        var md = new StringBuilder();
        views.image(md, view, file, project, folder);
        return md.toString();
    }

    /** What the generated system draws of itself, when it is there. */
    private static String drawn(String architecture, String heading) {
        var says = ArchitectureDocument.section(architecture, heading);
        return says.isEmpty() ? "" : says + "\n\n";
    }

    private String derived(String name) {
        return HlaDocumentRenderer.part(name, model, es);
    }

    // ------------------------------------------------------------------ 1. introduction and goals

    private String goals() {
        return model.projects().stream().map(p -> p.objective()).filter(o -> !blank(o)).map(String::strip).collect(Collectors.joining("\n\n"));
    }

    private String requirements() {
        var requirements = all(RequirementEntity.class);
        var analyses = all(FunctionalAnalysisEntity.class);
        if (requirements.isEmpty() && analyses.isEmpty()) return "";
        var md = new StringBuilder("| ").append(t("Análisis | Para qué | Requisitos | Cómo están", "Analysis | What for | Requirements | How they stand")).append(" |\n|---|---|---|---|\n");
        var gathered = new LinkedHashSet<String>();
        for (var a : analyses) {
            gathered.addAll(a.requirementIds());
            row(md, "**" + text(a.name()) + "**", or(text(a.objective())), count(a.requirementIds().stream().map(trace::requirement).filter(Objects::nonNull).toList()));
        }
        var loose = requirements.stream().filter(r -> !gathered.contains(r.id())).toList();
        if (!loose.isEmpty()) row(md, "_" + t("Sin análisis", "In no analysis") + "_", "—", count(loose));
        return md.append('\n').append(t("Los requisitos uno a uno, con lo que resuelve cada uno, los escribe `mvn modux:af`.",
                "`mvn modux:af` writes the requirements one by one, with what resolves each.")).toString();
    }

    /** «4 | 3 Proven, 1 Unresolved»: what needs attention first. */
    private String count(List<RequirementEntity> requirements) {
        var by = requirements.stream().collect(Collectors.groupingBy(trace::state, TreeMap::new, Collectors.counting()));
        return requirements.size() + " | " + or(by.entrySet().stream().map(e -> e.getValue() + " " + trace.label(e.getKey()).toLowerCase(java.util.Locale.ROOT)).collect(Collectors.joining(", ")));
    }

    private List<RequirementEntity> quality(Comparator<RequirementEntity> order) {
        return all(RequirementEntity.class).stream().filter(RequirementEntity::nonFunctional).sorted(order).toList();
    }

    private static final Comparator<RequirementEntity> BY_CATEGORY = Comparator.comparing((RequirementEntity r) -> blank(r.category()) ? "\uffff" : r.category().strip().toLowerCase(java.util.Locale.ROOT));

    private String qualityGoals() {
        return quality(BY_CATEGORY).stream().map(r -> "- " + (blank(r.category()) ? "" : "**" + text(r.category()) + "**: ") + text(r.name())
                + (blank(r.criterion()) ? "" : " — " + text(r.criterion()))).collect(Collectors.joining("\n"));
    }

    private String stakeholders() {
        var md = new StringBuilder();
        if (!model.roles().isEmpty()) {
            md.append("| ").append(t("Quién | Qué hace aquí", "Who | What they do here")).append(" |\n|---|---|\n");
            for (var role : sorted(model.roles(), RoleEntity::name)) row(md, "**" + text(role.name()) + "**", or(text(role.description())));
            md.append('\n');
        }
        return md.append(designs(HlaEntity::stakeholders)).toString();
    }

    // ------------------------------------------------------------------ 2. constraints, 3. context, 4. strategy

    private String constraints() {
        var md = new StringBuilder(designs(HlaEntity::constraints));
        var targets = new TreeMap<String, List<String>>();
        for (var s : model.services()) targets.computeIfAbsent(blank(s.targetProfile()) ? "java-spring-boot" : s.targetProfile(), k -> new ArrayList<>()).add(text(s.name()));
        if (!targets.isEmpty()) {
            md.append("\n\n").append(t("Con qué se construye cada servicio:", "What each service is built with:")).append("\n\n");
            targets.forEach((profile, names) -> md.append("- `").append(profile).append("`: ").append(names.stream().sorted().collect(Collectors.joining(", "))).append('\n'));
        }
        return md.toString();
    }

    private String context() {
        var systems = sorted(all(SystemEntity.class).stream().filter(s -> blank(s.parentSystemId())).toList(), SystemEntity::name);
        var roles = sorted(model.roles(), RoleEntity::name);
        var externals = sorted(model.externalSystems(), ExternalSystemEntity::name);
        if (systems.isEmpty() && roles.isEmpty() && externals.isEmpty()) return "";
        var md = new StringBuilder("```mermaid\nflowchart LR\n");
        var node = new LinkedHashMap<String, String>();
        // whoever has no line to one of our systems has it to the only one there is
        String root = systems.size() == 1 ? systems.getFirst().id() : systems.isEmpty() ? "" : null;
        if (systems.isEmpty()) box(md, node, "", "[\"%s\"]", model.projects().isEmpty() ? t("El sistema", "The system") : model.projects().getFirst().name());
        for (var s : systems) box(md, node, s.id(), "[\"%s\"]", s.name());
        for (var r : roles) box(md, node, r.id(), "([\"%s\"])", r.name());
        for (var e : externals) box(md, node, e.id(), "[[\"%s\"]]", e.name());
        var lines = new LinkedHashSet<String>();
        var linked = new LinkedHashSet<String>();
        var outer = new LinkedHashMap<String, String>(); // a part of a system is that system from here
        for (var s : all(SystemEntity.class)) outer.put(s.id(), outermost(s));
        for (var r : all(ArchimateRelationEntity.class)) {
            String from = outer.getOrDefault(r.sourceId(), r.sourceId()), to = outer.getOrDefault(r.targetId(), r.targetId());
            if (!node.containsKey(from) || !node.containsKey(to) || from.equals(to)) continue;
            linked.add(from);
            linked.add(to);
            lines.add("  " + node.get(from) + " -->" + (blank(r.label()) ? "" : "|\"" + label(r.label()) + "\"|") + " " + node.get(to));
        }
        if (root != null) {
            for (var r : roles) if (!linked.contains(r.id())) lines.add("  " + node.get(r.id()) + " --> " + node.get(root));
            for (var e : externals) if (!linked.contains(e.id())) lines.add("  " + (e.direction() == ExternalSystemDirection.INBOUND ? node.get(e.id()) + " --> " + node.get(root)
                    : node.get(root) + (e.direction() == ExternalSystemDirection.BOTH ? " <--> " : " --> ") + node.get(e.id())));
        }
        lines.forEach(l -> md.append(l).append('\n'));
        md.append("```\n\n");
        if (!systems.isEmpty()) {
            for (var s : systems) md.append("- **").append(text(s.name())).append("**").append(blank(s.description()) ? "" : ": " + text(s.description())).append('\n');
            md.append('\n');
        }
        if (!externals.isEmpty()) {
            md.append("| ").append(t("Sistema externo | Qué es | Por dónde | De quién", "External system | What it is | Through | Whose")).append(" |\n|---|---|---|---|\n");
            for (var e : externals) row(md, "**" + text(e.name()) + "**", or(text(e.description())), e.protocol() == null ? "—" : e.protocol().name(), or(text(e.owner())));
        }
        return md.toString();
    }

    private String outermost(SystemEntity system) {
        var seen = new java.util.HashSet<String>();
        var at = system;
        while (!blank(at.parentSystemId()) && seen.add(at.id())) {
            var parent = trace.element(at.parentSystemId());
            if (!(parent instanceof SystemEntity p)) break;
            at = p;
        }
        return at.id();
    }

    private static void box(StringBuilder md, Map<String, String> node, String id, String shape, String name) {
        node.put(id, "n" + node.size());
        md.append("  ").append(node.get(id)).append(shape.formatted(label(name))).append('\n');
    }

    // ------------------------------------------------------------------ 6. runtime

    private String runtime() {
        var md = new StringBuilder();
        for (var w : sorted(model.workflows(), w -> w.name())) {
            md.append("### ").append(text(w.name())).append("\n\n");
            if (!blank(w.description())) md.append(text(w.description())).append("\n\n");
            if (!blank(w.triggerEvent())) md.append(t("Empieza cuando ocurre ", "It starts when ")).append(text(w.triggerEvent())).append(t(".", " happens."))
                    .append(blank(w.onCompletionEventName()) ? "" : t(" Al terminar publica ", " When it ends it publishes ") + text(w.onCompletionEventName()) + ".").append("\n\n");
            if (w.steps() == null || w.steps().isEmpty()) continue;
            md.append("```mermaid\nflowchart LR\n");
            var node = new LinkedHashMap<String, String>();
            for (var s : w.steps()) box(md, node, s.id(), "[\"%s\"]", s.name() == null ? s.id() : s.name());
            for (var s : w.steps()) {
                if (s.dependsOnStepIds() != null) for (var before : s.dependsOnStepIds()) if (node.containsKey(before)) md.append("  ").append(node.get(before)).append(" --> ").append(node.get(s.id())).append('\n');
                if (node.containsKey(s.timeoutStepId())) md.append("  ").append(node.get(s.id())).append(" -.->|\"")
                        .append(label(blank(s.deadline()) ? t("vence", "out of time") : t("vence: ", "after ") + s.deadline())).append("\"| ").append(node.get(s.timeoutStepId())).append('\n');
            }
            md.append("```\n\n| ").append(t("Paso | Quién o qué lo hace | Para deshacerlo", "Step | Who or what does it | To undo it")).append(" |\n|---|---|---|\n");
            for (var s : w.steps()) row(md, text(s.name() == null ? s.id() : s.name()), or(doer(s)), blank(s.compensationUseCaseId()) ? "—" : trace.named(s.compensationUseCaseId()));
            md.append('\n');
        }
        return md.append(derived("processes")).append("\n\n").append(designs(HlaEntity::runtimeNotes)).toString();
    }

    private String doer(WorkflowStepEntity s) {
        return Stream.of(s.roleId(), s.agentId(), s.targetUseCaseId(), s.handoffWorkflowId()).filter(id -> !blank(id)).map(trace::named).collect(Collectors.joining(", "));
    }

    // ------------------------------------------------------------------ 10 to 12. quality, risks, glossary

    private String quality() {
        var requirements = quality(BY_CATEGORY);
        if (requirements.isEmpty()) return "";
        var md = new StringBuilder("| ").append(t("Sobre qué | Requisito | Cómo se sabe | Con qué se resuelve | Estado", "About | Requirement | How it is known | What resolves it | State")).append(" |\n|---|---|---|---|---|\n");
        for (var r : requirements) {
            var state = trace.state(r);
            row(md, or(text(r.category())), Traceability.title(r), or(text(r.criterion())), or(trace.resolvers(r.id()).stream().map(trace::named).sorted().collect(Collectors.joining(", "))),
                    state.compareTo(RequirementState.PENDING) < 0 ? "**" + trace.label(state) + "**" : trace.label(state));
        }
        return md.toString();
    }

    private String risks() {
        var open = model.decisions().stream().anyMatch(d -> d.status() == io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus.PROPOSED);
        return designs(HlaEntity::risks) + (open ? "\n\n" + t("Decisiones por tomar:", "Decisions still to be taken:") + "\n\n" + derived("open-points") : "");
    }

    private record Term(String name, String kind, String description) { }

    private String glossary() {
        var terms = new ArrayList<Term>();
        var silent = new ArrayList<String>();
        model.boundedContexts().forEach(x -> term(terms, silent, x.name(), t("contexto", "context"), x.description()));
        model.aggregates().forEach(x -> term(terms, silent, x.name(), t("agregado", "aggregate"), x.description()));
        model.entities().forEach(x -> term(terms, null, x.name(), t("entidad", "entity"), x.description()));
        model.valueObjects().forEach(x -> term(terms, null, x.name(), t("objeto de valor", "value object"), x.description()));
        model.domainEvents().forEach(x -> term(terms, null, x.name(), t("evento", "event"), x.description()));
        model.roles().forEach(x -> term(terms, null, x.name(), t("rol", "role"), x.description()));
        if (terms.isEmpty()) return "";
        terms.sort(Comparator.comparing((Term x) -> x.name().toLowerCase(java.util.Locale.ROOT)).thenComparing(Term::kind));
        var md = new StringBuilder("| ").append(t("Término | Qué es | Significado", "Term | What it is | Meaning")).append(" |\n|---|---|---|\n");
        for (var x : terms) row(md, "**" + text(x.name()) + "**", x.kind(), text(x.description()));
        if (!silent.isEmpty()) md.append("\n_").append(t("Sin descripción en el modelo: ", "Without a description in the model: ")).append(silent.stream().sorted().map(Traceability::text).collect(Collectors.joining(", "))).append("._\n");
        return md.toString();
    }

    private static void term(List<Term> terms, List<String> silent, String name, String kind, String description) {
        if (blank(name)) return;
        if (!blank(description)) terms.add(new Term(name, kind, description));
        else if (silent != null) silent.add(name);
    }

    // ------------------------------------------------------------------

    /** What each design says about that, under its name; the name is not said when there is only one. */
    @SafeVarargs
    private String designs(Function<HlaEntity, String>... says) {
        var hlas = all(HlaEntity.class);
        return hlas.stream().map(h -> {
            var said = Stream.of(says).map(f -> f.apply(h)).filter(s -> !blank(s)).map(s -> s.strip().lines().map(Traceability::text).collect(Collectors.joining("  \n"))).toList();
            return said.isEmpty() ? "" : (hlas.size() == 1 ? "" : "**" + text(h.name()) + "**\n\n") + String.join("\n\n", said);
        }).filter(s -> !s.isEmpty()).collect(Collectors.joining("\n\n"));
    }

    private <T> List<T> all(Class<T> type) {
        return elements.stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static <T> List<T> sorted(List<T> all, Function<T, String> name) {
        return all.stream().sorted(Comparator.comparing(x -> Objects.toString(name.apply(x), "").toLowerCase(java.util.Locale.ROOT))).toList();
    }

    /** A cell may bring its own bar: «3 | two proven» is two of them. */
    private static void row(StringBuilder md, String... cells) {
        md.append("| ").append(String.join(" | ", cells)).append(" |\n");
    }

    private static String label(String name) {
        return Objects.toString(name, "").replaceAll("\\s+", " ").strip().replace("&", "&amp;").replace("\"", "#quot;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String or(String text) {
        return blank(text) ? "—" : text;
    }

    private String t(String spanish, String english) {
        return es ? spanish : english;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** The first template: the twelve chapters, with nothing but the marks. */
    static String template(String name, boolean es) {
        return (es ? """
                # %s — Arquitectura

                ## 1. Introducción y objetivos

                {{modux:goals}}

                ### Requisitos

                {{modux:requirements}}

                ### Objetivos de calidad

                {{modux:quality-goals}}

                ### Interesados

                {{modux:stakeholders}}

                ## 2. Restricciones

                {{modux:constraints}}

                ## 3. Contexto y alcance

                {{modux:context}}

                ## 4. Estrategia de solución

                {{modux:strategy}}

                ## 5. Vista de bloques

                {{modux:building-blocks}}

                ### Contratos

                {{modux:contracts}}

                ## 6. Vista de ejecución

                {{modux:runtime}}

                ## 7. Vista de despliegue

                {{modux:deployment}}

                ## 8. Conceptos transversales

                {{modux:crosscutting}}

                ### Ciclos de vida

                {{modux:lifecycles}}

                ## 9. Decisiones de arquitectura

                {{modux:decisions}}

                ## 10. Requisitos de calidad

                {{modux:quality}}

                ## 11. Riesgos y deuda técnica

                {{modux:risks}}

                ### Obsoleto

                {{modux:deprecated}}

                ### Previsto

                {{modux:planned}}

                ## 12. Glosario

                {{modux:glossary}}

                ---

                La estructura sigue la de [arc42](https://arc42.org).
                """ : """
                # %s — Architecture

                ## 1. Introduction and goals

                {{modux:goals}}

                ### Requirements

                {{modux:requirements}}

                ### Quality goals

                {{modux:quality-goals}}

                ### Stakeholders

                {{modux:stakeholders}}

                ## 2. Constraints

                {{modux:constraints}}

                ## 3. Context and scope

                {{modux:context}}

                ## 4. Solution strategy

                {{modux:strategy}}

                ## 5. Building block view

                {{modux:building-blocks}}

                ### Contracts

                {{modux:contracts}}

                ## 6. Runtime view

                {{modux:runtime}}

                ## 7. Deployment view

                {{modux:deployment}}

                ## 8. Crosscutting concepts

                {{modux:crosscutting}}

                ### Lifecycles

                {{modux:lifecycles}}

                ## 9. Architecture decisions

                {{modux:decisions}}

                ## 10. Quality requirements

                {{modux:quality}}

                ## 11. Risks and technical debt

                {{modux:risks}}

                ### Deprecated

                {{modux:deprecated}}

                ### Planned

                {{modux:planned}}

                ## 12. Glossary

                {{modux:glossary}}

                ---

                The structure follows [arc42](https://arc42.org).
                """).formatted(text(name));
    }
}
