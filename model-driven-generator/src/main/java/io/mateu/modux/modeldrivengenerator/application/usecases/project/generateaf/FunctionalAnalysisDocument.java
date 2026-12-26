package io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.RequirementRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.TemplateEscapes;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The document of a functional analysis: what is asked for, and a traceability matrix with what
 * resolves each requirement and what proves it. What needs attention goes first. In the project's language.
 */
final class FunctionalAnalysisDocument {

    private final Map<String, Object> byId = new HashMap<>();
    private final Map<String, Set<String>> resolvers;
    private final Map<String, String> contextOf = new HashMap<>();
    /** The names of what lives inside an element (a rule, an operation), by id. */
    private final Map<String, String> pieces = new HashMap<>();
    /** The scenarios that prove each requirement, by id. */
    private final Map<String, List<Proof>> scenarios = new HashMap<>();
    private final boolean es;

    private record Proof(String name, ScenarioOutcome outcome) {}

    FunctionalAnalysisDocument(Collection<?> elements, boolean es, Map<String, ScenarioOutcome> outcomes) {
        this.es = es;
        for (var element : elements) {
            if (element instanceof Identifiable i && i.id() != null) byId.putIfAbsent(i.id(), element);
            if (element instanceof BoundedContextEntity c && c.useCaseIds() != null) c.useCaseIds().forEach(id -> contextOf.putIfAbsent(id, c.name()));
            if (element instanceof UseCaseEntity u && u.scenarios() != null) {
                for (var s : u.scenarios()) {
                    var proof = new Proof(u.name() + ": " + (blank(s.name()) ? s.id() : s.name()), outcomes.getOrDefault(u.id() + "/" + s.id(), ScenarioOutcome.PENDING));
                    s.requirementIds().stream().distinct().forEach(id -> scenarios.computeIfAbsent(id, k -> new java.util.ArrayList<>()).add(proof));
                }
            }
        }
        resolvers = RequirementRules.resolvers(elements);
        var json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
        elements.forEach(element -> pieces(json.valueToTree(element)));
    }

    private void pieces(com.fasterxml.jackson.databind.JsonNode node) {
        if (node.isObject() && node.path("id").isTextual() && node.path("name").isTextual()) pieces.putIfAbsent(node.get("id").asText(), node.get("name").asText());
        node.forEach(this::pieces);
    }

    String markdown(FunctionalAnalysisEntity analysis) {
        var md = new StringBuilder("# ").append(text(analysis.name())).append("\n\n> ")
                .append(t("Escrito por `mvn modux:af` a partir del modelo. No editar.", "Written by `mvn modux:af` from the model. Do not edit."))
                .append("\n\n");
        section(md, t("Objetivo", "Objective"), analysis.objective());
        section(md, t("Descripción", "Description"), analysis.description());
        section(md, t("Fuera de alcance", "Out of scope"), analysis.outOfScope());
        section(md, t("Origen", "Source"), analysis.source());

        var requirements = analysis.requirementIds().stream().map(byId::get)
                .filter(RequirementEntity.class::isInstance).map(RequirementEntity.class::cast).toList();
        if (!requirements.isEmpty()) {
            var byState = requirements.stream().collect(Collectors.groupingBy(this::state, java.util.TreeMap::new, Collectors.toList()));
            md.append("## ").append(t("Trazabilidad", "Traceability")).append("\n\n")
                    .append(byState.entrySet().stream().map(e -> label(e.getKey()) + ": " + e.getValue().size()).collect(Collectors.joining(" · ")))
                    .append(t(" (de ", " (of ")).append(requirements.size()).append(").\n\n| ")
                    .append(t("Requisito | Tipo | Estado | Con qué se resuelve | Escenarios que lo prueban", "Requirement | Kind | State | What resolves it | Scenarios that prove it"))
                    .append(" |\n|---|---|---|---|---|\n");
            byState.forEach((state, those) -> those.forEach(r -> md.append("| ")
                    .append(title(r)).append(" | ").append(r.nonFunctional() ? t("No funcional", "Non-functional") : t("Funcional", "Functional"))
                    .append(" | ").append(state.compareTo(RequirementState.PENDING) < 0 ? "**" + label(state) + "**" : label(state))
                    .append(" | ").append(resolvedBy(r)).append(" | ").append(provenBy(r)).append(" |\n")));
            md.append('\n').append(t("Con qué se resuelve es lo que dice el diseño. «Probado» es que pasan los tests de todos sus escenarios, "
                            + "sin cambios en el código desde entonces. «Con evidencia» es la palabra de alguien: modux no la ha comprobado.",
                    "What resolves it is what the design says. “Proven” is that the tests of all its scenarios pass, "
                            + "with no change in the code since. “With evidence” is somebody's word: modux has not checked it.")).append("\n\n");
        }
        requirements(md, t("Requisitos funcionales", "Functional requirements"), requirements.stream().filter(r -> !r.nonFunctional()).toList());
        requirements(md, t("Requisitos no funcionales", "Non-functional requirements"), requirements.stream().filter(RequirementEntity::nonFunctional).toList());
        useCases(md, analysis);
        return md.toString().stripTrailing() + "\n";
    }

    private void requirements(StringBuilder md, String heading, List<RequirementEntity> all) {
        // those with nothing more to say are already in the matrix
        var requirements = all.stream().filter(r -> r.nonFunctional() || !blank(r.description()) || !blank(r.criterion()) || !blank(r.evidence())).toList();
        if (requirements.isEmpty()) return;
        md.append("## ").append(heading).append("\n\n");
        for (var r : requirements) {
            md.append("### ").append(title(r)).append("\n\n");
            if (!blank(r.category())) fact(md, t("Categoría", "Category"), r.category());
            if (!blank(r.description())) md.append(prose(r.description())).append("\n\n");
            if (!blank(r.criterion())) fact(md, t("Criterio", "Criterion"), r.criterion());
            else if (r.nonFunctional()) md.append("**").append(t("Falta decir cómo se sabe que se cumple.", "It does not say yet how it is known to be met.")).append("**\n\n");
            if (!blank(r.evidence())) fact(md, t("Evidencia (hecha fuera de modux)", "Evidence (made outside modux)"), r.evidence());
        }
    }

    private void useCases(StringBuilder md, FunctionalAnalysisEntity analysis) {
        var useCases = analysis.useCaseIds().stream().map(byId::get)
                .filter(UseCaseEntity.class::isInstance).map(UseCaseEntity.class::cast).toList();
        if (useCases.isEmpty()) return;
        md.append("## ").append(t("Casos de uso", "Use cases")).append("\n\n| ")
                .append(t("Caso de uso | Qué hace | Contexto | Requisitos", "Use case | What it does | Context | Requirements")).append(" |\n|---|---|---|---|\n");
        for (var u : useCases) {
            var context = contextOf.get(u.id());
            md.append("| ").append(text(blank(u.title()) ? u.name() : u.title())).append(" | ").append(text(u.description())).append(" | ")
                    .append(context == null ? "_" + t("Por diseñar", "Not designed yet") + "_" : text(context)).append(" | ")
                    .append(analysis.requirementIds().stream().filter(id -> resolvers.getOrDefault(id, Set.of()).contains(u.id()))
                            .map(byId::get).filter(RequirementEntity.class::isInstance).map(RequirementEntity.class::cast)
                            .map(r -> text(blank(r.code()) ? r.name() : r.code())).collect(Collectors.joining(", "))).append(" |\n");
        }
        md.append('\n');
    }

    private RequirementState state(RequirementEntity r) {
        return RequirementState.of(!resolvers.getOrDefault(r.id(), Set.of()).isEmpty(), !blank(r.evidence()),
                scenarios.getOrDefault(r.id(), List.of()).stream().map(Proof::outcome).toList());
    }

    private String label(RequirementState state) {
        return es ? state.es : state.en;
    }

    private String provenBy(RequirementEntity r) {
        return scenarios.getOrDefault(r.id(), List.of()).stream().map(p -> text(p.name()) + " (" + switch (p.outcome()) {
            case PASSES -> t("pasa", "passes");
            case FAILS -> "**" + t("falla", "fails") + "**";
            case PENDING -> t("pendiente", "pending");
        } + ")").collect(Collectors.joining(", "));
    }

    private String resolvedBy(RequirementEntity r) {
        return resolvers.getOrDefault(r.id(), Set.of()).stream().map(id -> {
            var element = byId.get(id);
            return element == null ? text(pieces.getOrDefault(id, id)) : text(Objects.requireNonNullElse(name(element), id)) + " (" + text(kind(element)) + ")";
        }).collect(Collectors.joining(", "));
    }

    private static String name(Object element) {
        try {
            return element.getClass().getMethod("name").invoke(element) instanceof String s && !s.isBlank() ? s : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static final Map<String, String> SPANISH = Map.ofEntries(Map.entry("use case", "caso de uso"), Map.entry("aggregate", "agregado"),
            Map.entry("bounded context", "contexto"), Map.entry("decision", "decisión"), Map.entry("service", "servicio"),
            Map.entry("domain service", "servicio de dominio"), Map.entry("query service", "servicio de consulta"),
            Map.entry("external system", "sistema externo"), Map.entry("gateway", "pasarela"), Map.entry("domain event", "evento"),
            Map.entry("page", "página"), Map.entry("role", "rol"), Map.entry("identity provider", "proveedor de identidad"),
            Map.entry("scheduled trigger", "tarea programada"), Map.entry("read model", "modelo de lectura"));

    /** BoundedContextEntity: «bounded context». */
    private String kind(Object element) {
        var kind = element.getClass().getSimpleName().replaceFirst("(?<=.)Entity$", "").replaceAll("(?<=[a-z])(?=[A-Z])", " ").toLowerCase(java.util.Locale.ROOT);
        return es ? SPANISH.getOrDefault(kind, kind) : kind;
    }

    private static String title(RequirementEntity r) {
        return (blank(r.code()) ? "" : text(r.code()) + " · ") + text(r.name());
    }

    private static void fact(StringBuilder md, String what, String value) {
        md.append("- **").append(what).append(":** ").append(text(value)).append("\n\n");
    }

    private static void section(StringBuilder md, String heading, String value) {
        if (!blank(value)) md.append("## ").append(heading).append("\n\n").append(prose(value)).append("\n\n");
    }

    /** Text with its paragraphs and lines kept. */
    private static String prose(String value) {
        return value.strip().lines().map(FunctionalAnalysisDocument::text).collect(Collectors.joining("  \n"));
    }

    private static String text(String value) {
        return TemplateEscapes.markdownText(value == null ? "" : value.strip());
    }

    private String t(String spanish, String english) {
        return es ? spanish : english;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
