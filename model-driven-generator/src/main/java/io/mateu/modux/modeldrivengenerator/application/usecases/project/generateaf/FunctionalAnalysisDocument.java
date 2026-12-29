package io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf;

import static io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability.text;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.Drawing;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RoleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * The document of a functional analysis: what is asked for, and a traceability matrix with what
 * resolves each requirement and what proves it. What needs attention goes first. In the project's language.
 */
final class FunctionalAnalysisDocument {

    private final Traceability model;
    private final Map<String, String> contextOf = new HashMap<>();
    private final List<RoleEntity> roles;
    private final boolean es;

    FunctionalAnalysisDocument(Traceability model, Collection<?> elements, boolean es) {
        this.model = model;
        this.es = es;
        this.roles = elements.stream().filter(RoleEntity.class::isInstance).map(RoleEntity.class::cast).toList();
        for (var element : elements) {
            if (element instanceof BoundedContextEntity c && c.useCaseIds() != null) c.useCaseIds().forEach(id -> contextOf.putIfAbsent(id, c.name()));
        }
    }

    String markdown(FunctionalAnalysisEntity analysis) {
        var md = new StringBuilder("# ").append(text(analysis.name())).append("\n\n> ")
                .append(t("Escrito por `mvn modux:af` a partir del modelo. No editar.", "Written by `mvn modux:af` from the model. Do not edit."))
                .append("\n\n");
        section(md, t("Objetivo", "Objective"), analysis.objective());
        section(md, t("Descripción", "Description"), analysis.description());
        section(md, t("Fuera de alcance", "Out of scope"), analysis.outOfScope());
        section(md, t("Origen", "Source"), analysis.source());

        var requirements = analysis.requirementIds().stream().map(model::requirement).filter(Objects::nonNull).toList();
        impact(md, analysis, requirements);
        if (!requirements.isEmpty()) {
            var byState = requirements.stream().collect(Collectors.groupingBy(model::state, java.util.TreeMap::new, Collectors.toList()));
            md.append("## ").append(t("Trazabilidad", "Traceability")).append("\n\n")
                    .append(byState.entrySet().stream().map(e -> model.label(e.getKey()) + ": " + e.getValue().size()).collect(Collectors.joining(" · ")))
                    .append(t(" (de ", " (of ")).append(requirements.size()).append(").\n\n| ")
                    .append(t("Requisito | Tipo | Estado | Con qué se resuelve | Escenarios que lo prueban", "Requirement | Kind | State | What resolves it | Scenarios that prove it"))
                    .append(" |\n|---|---|---|---|---|\n");
            byState.forEach((state, those) -> those.forEach(r -> md.append("| ")
                    .append(Traceability.title(r)).append(" | ").append(r.nonFunctional() ? t("No funcional", "Non-functional") : t("Funcional", "Functional"))
                    .append(" | ").append(state.compareTo(RequirementState.PENDING) < 0 ? "**" + model.label(state) + "**" : model.label(state))
                    .append(" | ").append(model.resolvedBy(r)).append(" | ").append(model.provenBy(r)).append(" |\n")));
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

    /** What it is for, who gets it, what they ask for and what gives it to them. Nothing to draw until some use case does. */
    private void impact(StringBuilder md, FunctionalAnalysisEntity analysis, List<RequirementEntity> requirements) {
        var drawing = new Drawing("LR");
        drawing.box("goal", "([\"%s\"])", analysis.name(), "store");
        var given = false;
        for (var r : requirements.stream().filter(r -> !r.nonFunctional()).toList()) {
            var useCases = model.resolvers(r.id()).stream().map(model::element).filter(UseCaseEntity.class::isInstance).map(UseCaseEntity.class::cast).toList();
            var asked = blank(r.code()) ? r.name() : r.code() + " · " + r.name();
            if (useCases.isEmpty()) {
                drawing.box("asked:" + r.id(), "[\"%s\"]", asked, "external");
                drawing.line("goal", "asked:" + r.id(), "", true);
            }
            for (var u : useCases) {
                given = true;
                drawing.box("given:" + u.id(), "[\"%s\"]", blank(u.title()) ? u.name() : u.title(), "container");
                var who = who(u);
                for (var actor : who.isEmpty() ? List.of("") : who) {
                    var asks = "asked:" + actor + ":" + r.id();
                    drawing.box(asks, "[\"%s\"]", asked, "external");
                    if (actor.isEmpty()) drawing.line("goal", asks, "", false);
                    else {
                        drawing.box("who:" + actor, "([\"%s\"])", actor, "person");
                        drawing.line("goal", "who:" + actor, "", false);
                        drawing.line("who:" + actor, asks, "", false);
                    }
                    drawing.line(asks, "given:" + u.id(), "", false);
                }
            }
        }
        if (!given) return;
        md.append("## ").append(t("Mapa de impacto", "Impact map")).append("\n\n").append(drawing).append('\n')
                .append(t("Para qué es, quién lo recibe, qué pide y qué caso de uso se lo da. Con línea de puntos, lo que todavía no da ninguno.",
                        "What it is for, who gets it, what they ask for and which use case gives it. Dotted, what none gives yet.")).append("\n\n");
    }

    /** The people who may run it, by their names, said from either side. */
    private List<String> who(UseCaseEntity useCase) {
        var said = useCase.allowedRoles() == null ? List.<String>of() : useCase.allowedRoles();
        return roles.stream().filter(r -> said.contains(r.name()) || said.contains(r.id())
                || r.allowedUseCaseIds() != null && r.allowedUseCaseIds().contains(useCase.id())).map(RoleEntity::name).distinct().toList();
    }

    private void requirements(StringBuilder md, String heading, List<RequirementEntity> all) {
        // those with nothing more to say are already in the matrix
        var requirements = all.stream().filter(r -> r.nonFunctional() || !blank(r.description()) || !blank(r.criterion()) || !blank(r.evidence())).toList();
        if (requirements.isEmpty()) return;
        md.append("## ").append(heading).append("\n\n");
        for (var r : requirements) {
            md.append("### ").append(Traceability.title(r)).append("\n\n");
            if (!blank(r.category())) fact(md, t("Categoría", "Category"), r.category());
            if (!blank(r.description())) md.append(prose(r.description())).append("\n\n");
            if (!blank(r.criterion())) fact(md, t("Criterio", "Criterion"), r.criterion());
            else if (r.nonFunctional()) md.append("**").append(t("Falta decir cómo se sabe que se cumple.", "It does not say yet how it is known to be met.")).append("**\n\n");
            if (!blank(r.evidence())) fact(md, t("Evidencia (hecha fuera de modux)", "Evidence (made outside modux)"), r.evidence());
        }
    }

    private void useCases(StringBuilder md, FunctionalAnalysisEntity analysis) {
        var useCases = analysis.useCaseIds().stream().map(model::element)
                .filter(UseCaseEntity.class::isInstance).map(UseCaseEntity.class::cast).toList();
        if (useCases.isEmpty()) return;
        md.append("## ").append(t("Casos de uso", "Use cases")).append("\n\n| ")
                .append(t("Caso de uso | Qué hace | Contexto | Requisitos", "Use case | What it does | Context | Requirements")).append(" |\n|---|---|---|---|\n");
        for (var u : useCases) {
            var context = contextOf.get(u.id());
            md.append("| ").append(text(blank(u.title()) ? u.name() : u.title())).append(" | ").append(text(u.description())).append(" | ")
                    .append(context == null ? "_" + t("Por diseñar", "Not designed yet") + "_" : text(context)).append(" | ")
                    .append(analysis.requirementIds().stream().filter(id -> model.resolvers(id).contains(u.id()))
                            .map(model::requirement).filter(Objects::nonNull)
                            .map(r -> text(blank(r.code()) ? r.name() : r.code())).collect(Collectors.joining(", "))).append(" |\n");
        }
        md.append('\n');
    }

    private static void fact(StringBuilder md, String what, String value) {
        md.append("- **").append(what).append(":** ").append(text(value)).append("\n\n");
    }

    private static void section(StringBuilder md, String heading, String value) {
        if (!blank(value)) md.append("## ").append(heading).append("\n\n").append(prose(value)).append("\n\n");
    }

    /** Text with its paragraphs and lines kept. */
    private static String prose(String value) {
        return value.strip().lines().map(Traceability::text).collect(Collectors.joining("  \n"));
    }

    private String t(String spanish, String english) {
        return es ? spanish : english;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
