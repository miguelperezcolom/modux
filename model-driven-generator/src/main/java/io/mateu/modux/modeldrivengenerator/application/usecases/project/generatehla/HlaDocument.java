package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelSnapshot;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.RequirementState;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.HlaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ViewDocument;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Objects;
import java.util.stream.Collectors;

import static io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability.text;

/**
 * The document of one HLA: first what only a person knows (the summary, the views chosen and what to
 * see in them, the decisions), then how each requirement is resolved, then what the model says of what
 * those views show.
 */
final class HlaDocument {

    private final Traceability trace;
    private final ModelSnapshot model;
    private final boolean es;

    HlaDocument(Traceability trace, ModelSnapshot model, boolean es) {
        this.trace = trace;
        this.model = model;
        this.es = es;
    }

    /** {@code projectFolder}: where its views are named from; {@code folder}: where the document goes. */
    String markdown(HlaEntity hla, HlaScope scope, Path projectFolder, Path folder) {
        var md = new StringBuilder("# HLA — ").append(text(hla.name())).append("\n\n> ")
                .append(t("Escrito por `mvn modux:hla` a partir del modelo. No editar.", "Written by `mvn modux:hla` from the model. Do not edit.")).append("\n\n");
        var sections = new HlaDocumentRenderer.Sections();
        var analyses = hla.analysisIds().stream().map(trace::element).filter(FunctionalAnalysisEntity.class::isInstance).map(FunctionalAnalysisEntity.class::cast).toList();
        if (!blank(hla.summary()) || !analyses.isEmpty()) {
            heading(md, sections, t("Resumen", "Summary"));
            if (!blank(hla.summary())) md.append(hla.summary().strip().lines().map(Traceability::text).collect(Collectors.joining("  \n"))).append("\n\n");
            for (var a : analyses) {
                md.append("- ").append(t("Responde a", "It answers")).append(" **").append(text(a.name())).append("**")
                        .append(blank(a.objective()) ? "" : ": " + text(a.objective())).append('\n');
            }
            if (!analyses.isEmpty()) md.append('\n');
        }
        views(md, sections, hla, scope, projectFolder, folder);
        requirements(md, sections, analyses.stream().flatMap(a -> a.requirementIds().stream()).distinct().map(trace::requirement).filter(Objects::nonNull).toList(), scope);
        HlaDocumentRenderer.scoped(md, scope.of(model), es, sections);
        return md.toString().stripTrailing() + "\n";
    }

    private void views(StringBuilder md, HlaDocumentRenderer.Sections sections, HlaEntity hla, HlaScope scope, Path projectFolder, Path folder) {
        if (hla.views().isEmpty()) return;
        heading(md, sections, t("Vistas", "Views"));
        for (var shown : hla.views()) {
            var view = scope.views.get(shown.view());
            md.append("### ").append(text(view == null ? String.valueOf(shown.view()) : view.name())).append("\n\n");
            if (!blank(shown.comment())) md.append(text(shown.comment())).append("\n\n");
            if (view == null) {
                md.append("**").append(t("Esta vista no está en el proyecto.", "This view is not in the project.")).append("**\n\n");
                continue;
            }
            image(md, view, shown.view(), projectFolder, folder);
            md.append('[').append(text(shown.view())).append("](").append(link(projectFolder.resolve(shown.view()), folder)).append(")\n\n");
            var members = view.memberIds().stream().filter(trace::has).map(trace::named).distinct().toList();
            if (!members.isEmpty()) md.append(t("Muestra: ", "It shows: ")).append(String.join(", ", members)).append(".\n\n");
        }
    }

    /** The view as the editor drew it, and whether the model says something else since. */
    private void image(StringBuilder md, ViewDocument view, String file, Path projectFolder, Path folder) {
        var image = ViewImage.of(projectFolder.resolve(file));
        if (image == null) {
            md.append('_').append(t("Sin imagen: abre la vista en el editor y guárdala.", "No image: open the view in the editor and save it.")).append("_\n\n");
            return;
        }
        md.append("![").append(text(view.name())).append("](").append(link(image.file(), folder)).append(")\n\n");
        var now = new HashMap<String, String>();
        for (var id : view.memberIds()) if (trace.plainName(id) != null) now.put(id, trace.plainName(id));
        if (!now.equals(image.shows())) {
            md.append("**").append(t("El modelo ha cambiado desde esta imagen", "The model has changed since this image")).append("**: ")
                    .append(t("abre la vista en el editor y guárdala.", "open the view in the editor and save it.")).append("\n\n");
        }
    }

    private static String link(Path file, Path folder) {
        return folder.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize()).toString()
                .replace('\\', '/').replace(" ", "%20").replace("(", "%28").replace(")", "%29");
    }

    private void requirements(StringBuilder md, HlaDocumentRenderer.Sections sections, java.util.List<RequirementEntity> requirements, HlaScope scope) {
        if (requirements.isEmpty()) return;
        heading(md, sections, t("Cómo se resuelve cada requisito", "How each requirement is resolved"));
        md.append("| ").append(t("Requisito | Estado | Con qué se resuelve en este diseño", "Requirement | State | What resolves it in this design")).append(" |\n|---|---|---|\n");
        // what this design does not explain goes first
        requirements.stream().sorted(Comparator.comparing((RequirementEntity r) -> here(r, scope).isEmpty() ? 0 : 1).thenComparing(trace::state)).forEach(r -> {
            var state = trace.state(r);
            var here = here(r, scope);
            var label = trace.label(state);
            md.append("| ").append(Traceability.title(r)).append(" | ").append(state.compareTo(RequirementState.PENDING) < 0 ? "**" + label + "**" : label).append(" | ");
            if (!here.isEmpty()) md.append(here);
            else if (state == RequirementState.UNRESOLVED) md.append('—');
            else md.append("**").append(t("No sale en estas vistas", "Not in these views")).append("**: ")
                    .append(trace.resolvers(r.id()).stream().map(trace::named).collect(Collectors.joining(", ")));
            md.append(" |\n");
        });
        md.append('\n').append(t("«Probado» es que pasan los tests de todos sus escenarios. Lo demás es lo que dice el diseño.",
                "“Proven” is that the tests of all its scenarios pass. The rest is what the design says.")).append("\n\n");
    }

    private String here(RequirementEntity r, HlaScope scope) {
        return trace.resolvers(r.id()).stream().filter(scope::shows).map(trace::named).collect(Collectors.joining(", "));
    }

    private static void heading(StringBuilder md, HlaDocumentRenderer.Sections sections, String title) {
        md.append("## ").append(sections.next()).append(". ").append(title).append("\n\n");
    }

    private String t(String spanish, String english) {
        return es ? spanish : english;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
