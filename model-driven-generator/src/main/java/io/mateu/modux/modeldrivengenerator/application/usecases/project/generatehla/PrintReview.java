package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelSnapshot;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.HlaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ReviewProfile;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.Objects;
import java.util.stream.Collectors;

/** A single scoped review. All variable strings are plain text. SVG is only ever an image. */
record PrintReview(Traceability trace, ModelSnapshot model, boolean es, HlaEntity design,
                   HlaScope scope, Path project, StringBuilder out) {
    private static final String STYLE = """
        @page {size:A4; margin:18mm 17mm 20mm; @bottom-right {content:counter(page);font:10pt sans-serif}}
        *{box-sizing:border-box} body{max-width:176mm;margin:auto;color:#183149;font:11pt/1.45 system-ui,sans-serif;
        overflow-wrap:anywhere} header{border-top:4px solid #006e67;padding:12pt 0 6pt;color:#006e67}
        h1{font: bold 27pt Georgia,serif;margin:8pt 0} h2{color:#006e67;font-size:15pt;border-bottom:1px solid #9dbbb9;
        margin:18pt 0 6pt} h3{font-size:12pt;margin:12pt 0 4pt} h1,h2,h3,header{break-after:avoid}
        p{margin:4pt 0;white-space:pre-wrap;orphans:3;widows:3} article{break-inside:avoid}
        img{display:block;width:100%;max-height:162mm;object-fit:contain;margin:12pt auto}
        small{font-size:9pt;color:#475569} em{color:#983515} @media screen{body{padding:24px 12px}}
        @media print{section.view{break-inside:avoid}}
        """;

    String render(ReviewProfile profile) throws IOException {
        var title = switch (profile) {
            case TOGAF -> "HLA · TOGAF®";
            case ISO_42010 -> "HLA · ISO/IEC/IEEE 42010:2022";
            case ISO_29148 -> "AF · ISO/IEC/IEEE 29148:2018";
            case ISO_21502 -> t("Proyecto", "Project") + " · ISO 21502:2020";
            case ARC42 -> "DT · arc42";
            case LIFECYCLE -> t("Ciclo de vida", "Life cycle") + " · ISO/IEC/IEEE 12207:2026 · 15289:2019 · ISO/IEC 25010:2023";
        };
        out.append("<!doctype html><html lang=\"").append(es ? "es" : "en").append("\"><meta charset=utf-8>")
                .append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src data:; style-src 'unsafe-inline'\">")
                .append("<title>").append(title).append(" · ").append(escape(design.name())).append("</title><style>")
                .append(STYLE).append("</style><body><header>MODUX &nbsp; / &nbsp; ").append(title).append("</header>");
        tag("h1", design.name());
        tag("small", t("Guía de revisión adaptada. No acredita conformidad.", "Tailored review guide. No claim of conformity.") + " · " + design.id());
        field(t("Revisión y responsable", "Revision and owner"), design.revision());
        field(t("Resumen", "Summary"), design.summary());
        field(t("Interesados e inquietudes", "Stakeholders and concerns"), design.stakeholders());
        field(t("Principios y restricciones", "Principles and constraints"), design.constraints());
        analyses(profile);
        switch (profile) {
            case TOGAF -> {
                section(t("Arquitectura y transición", "Architecture and transition"));
                field(t("Situación actual", "Baseline"), design.baseline());
                field(t("Objetivo", "Target"), design.target());
                field(t("Brechas y dependencias", "Gaps and dependencies"), design.gaps());
                inventory();
                delivery();
                decisions();
                views();
            }
            case ISO_42010 -> {
                section(t("Sistema de interés", "System of interest"));
                field(t("Arquitectura objetivo", "Target architecture"), design.target());
                field(t("Correspondencias y divergencias", "Correspondences and discrepancies"), design.gaps());
                decisions();
                views();
            }
            case ISO_21502 -> {
                section(t("Plan y seguimiento", "Delivery plan"));
                delivery();
                field(t("Aceptación y evidencia", "Acceptance and evidence"), design.acceptance());
            }
            case ISO_29148 -> field(t("Aceptación y evidencia", "Acceptance and evidence"), design.acceptance());
            case ARC42 -> {
                section(t("Estrategia de solución", "Solution strategy"));
                field(t("Objetivo", "Target"), design.target());
                inventory();
                field(t("Ejecución y recuperación", "Runtime and recovery"), design.runtimeNotes());
                field(t("Riesgos y deuda", "Risks and debt"), design.risks());
                decisions();
                views();
            }
            case LIFECYCLE -> {
                section(t("Transición y operación", "Transition and operation"));
                delivery();
                field(t("Aceptación y evidencia", "Acceptance and evidence"), design.acceptance());
                field(t("Ejecución y recuperación", "Runtime and recovery"), design.runtimeNotes());
                field(t("Mantenimiento y titular del servicio", "Maintenance and service owner"), design.maintenance());
                field(t("Retirada y destino de los datos", "Retirement and data disposition"), design.retirement());
            }
        }
        return out.append("</body></html>\n").toString();
    }

    private void analyses(ReviewProfile profile) {
        section(t("Alcance y trazabilidad", "Scope and traceability"));
        if (design.analysisIds().isEmpty()) missing();
        boolean detailed = profile == ReviewProfile.ISO_29148 || profile == ReviewProfile.LIFECYCLE;
        for (String id : design.analysisIds()) {
            if (!(trace.element(id) instanceof FunctionalAnalysisEntity a)) {
                field(t("Análisis", "Analysis") + " · " + id, null);
                continue;
            }
            field(a.name(), a.objective());
            if (detailed || a.outOfScope() != null) field(t("Fuera de alcance", "Out of scope"), a.outOfScope());
            if (detailed) {
                field(t("Origen", "Source"), a.source());
                field(t("Casos de uso", "Use cases"), names(a.useCaseIds()));
            }
            if (a.requirementIds().isEmpty()) missing();
            for (var rid : a.requirementIds()) {
                var r = trace.requirement(rid);
                if (r == null) { field(rid, null); continue; }
                out.append("<article>");
                tag("h3", Objects.requireNonNullElse(r.code(), rid) + " · " + r.name());
                var resolvers = names(trace.resolvers(rid).stream().filter(scope::shows).sorted().toList());
                tag("p", (r.nonFunctional() ? t("Calidad", "Quality") : t("Funcional", "Functional"))
                        + " · " + trace.label(trace.state(r)) + " · " + t("En el diseño", "In this design") + " → "
                        + (resolvers.isBlank() ? t("Sin referencia en estas vistas", "No reference in these views") : resolvers));
                if (detailed) {
                    if (r.description() != null) tag("p", r.description());
                    if (r.category() != null) tag("p", r.category());
                    else if (r.nonFunctional()) field(t("Característica de calidad", "Quality characteristic"), null);
                    field(t("Criterio", "Criterion"), r.criterion());
                    field(t("Referencia de evidencia", "Evidence reference"), r.evidence());
                    if (profile == ReviewProfile.LIFECYCLE) {
                        for (var proof : trace.proofs(rid)) {
                            field(proof.key(), proof.name() + " · " + proof.outcome().name());
                        }
                    }
                }
                out.append("</article>");
            }
        }
    }

    private String names(java.util.Collection<String> ids) {
        return ids.stream().map(id -> Objects.requireNonNullElse(trace.plainName(id), id)).sorted()
                .collect(Collectors.joining(", "));
    }

    private void inventory() {
        var m = scope.of(model);
        section(t("Dominios de arquitectura", "Architecture domains"));
        field(t("Negocio · contextos", "Business · contexts"), names(m.boundedContexts().stream().map(x -> x.id()).toList()));
        field(t("Datos · agregados y modelos", "Data · aggregates and models"),
                names(java.util.stream.Stream.concat(m.aggregates().stream().map(x -> x.id()), m.models().stream().map(x -> x.id())).toList()));
        field(t("Aplicaciones · casos de uso", "Applications · use cases"), names(m.useCases().stream().map(x -> x.id()).toList()));
        for (var api : m.apis()) {
            tag("h3", api.name());
            for (var op : api.operations()) tag("p", String.join(" ", Objects.toString(op.httpMethod(), ""),
                    Objects.toString(op.path(), ""), Objects.toString(op.name(), "")));
        }
        field(t("Tecnología · servicios", "Technology · services"), names(m.services().stream().map(x -> x.id()).toList()));
    }

    private void delivery() {
        field(t("Transición e hitos", "Transition and milestones"), design.roadmap());
        field(t("Riesgos, responsables y mitigación", "Risks, owners and mitigation"), design.risks());
        field(t("Gobierno y control de cambios", "Governance and change control"), design.governance());
    }

    private void decisions() {
        section(t("Decisiones y justificación", "Decisions and rationale"));
        if (design.decisionIds().isEmpty()) missing();
        for (var id : design.decisionIds()) {
            var decision = model.decisions().stream().filter(d -> d.id().equals(id)).findFirst();
            if (decision.isEmpty()) { field(id, null); continue; }
            var d = decision.get();
            field(d.name() + " · " + Objects.toString(trace.decisions().status(d), "—"), d.decision());
            field(t("Justificación", "Rationale"), d.rationale());
        }
    }

    private void views() throws IOException {
        if (design.views().isEmpty()) { section(t("Vistas", "Views")); missing(); }
        int index = 0;
        for (var entry : design.views()) {
            var view = scope.views.get(entry.view());
            out.append("<section class=view>");
            section(t("Vista ", "View ") + (++index) + " · " + (view == null ? entry.view() : view.name()));
            field(t("Punto de vista y pregunta", "Viewpoint and concern"), entry.comment());
            if (view == null) tag("em", t("Vista ausente", "Missing view"));
            else {
                var path = project.resolve(entry.view()).normalize();
                var svg = path.resolveSibling(path.getFileName().toString().replaceFirst("\\.yaml$", ".svg"));
                var expected = new HashMap<String, String>();
                for (String id : view.memberIds()) if (trace.plainName(id) != null) expected.put(id, trace.plainName(id));
                var image = Files.isRegularFile(svg) && svg.toRealPath().startsWith(project.toRealPath())
                        && Files.size(svg) <= 8_388_608 ? ViewImage.of(path) : null;
                if (image == null || !expected.equals(image.shows())) {
                    tag("em", t("Imagen ausente o desactualizada. Guarda la vista en el editor.",
                            "Missing or stale image. Save the view in the editor."));
                } else {
                    out.append("<img alt=\"").append(escape(view.name())).append("\" src=\"data:image/svg+xml;base64,")
                            .append(Base64.getEncoder().encodeToString(Files.readAllBytes(svg))).append("\">");
                }
                field(t("Elementos", "Elements"), names(view.memberIds()));
                tag("small", entry.view());
            }
            out.append("</section>");
        }
    }

    private String t(String spanish, String english) { return es ? spanish : english; }
    private void section(String text) { tag("h2", text); }
    private void missing() { out.append("<em>").append(t("Pendiente de documentar", "To be documented")).append("</em>"); }
    private void field(String label, String value) {
        out.append("<p><strong>").append(escape(label)).append("</strong> · ");
        if (value == null || value.isBlank()) missing();
        else out.append(escape(value));
        out.append("</p>");
    }
    private void tag(String tag, String text) {
        out.append("<").append(tag).append(">").append(escape(text)).append("</").append(tag).append(">");
    }
    private static String escape(String text) { return HtmlUtils.htmlEscape(Objects.toString(text, "")); }
}
