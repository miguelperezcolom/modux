package io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.RequirementRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.TemplateEscapes;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What resolves each requirement of the model, what proves it and how it stands, in words for a
 * document. The one source of them for the analysis and for the design that answers it.
 */
public final class Traceability {

    public record Proof(String key, String name, ScenarioOutcome outcome) {}

    private final Map<String, Object> byId = new HashMap<>();
    private final Map<String, Set<String>> resolvers;
    /** The names of what lives inside an element (a rule, an operation), by id. */
    private final Map<String, String> pieces = new HashMap<>();
    /** The scenarios that prove each requirement, by id. */
    private final Map<String, List<Proof>> scenarios = new HashMap<>();
    private final io.mateu.modux.modeldrivengenerator.application.usecases.model.Decisions decisions;
    private final boolean es;

    /** {@code outcomes}: what each scenario answered, by {@code useCaseId/scenarioId}. */
    public Traceability(Collection<?> elements, boolean es, Map<String, ScenarioOutcome> outcomes) {
        this.es = es;
        decisions = new io.mateu.modux.modeldrivengenerator.application.usecases.model.Decisions(elements);
        resolvers = RequirementRules.resolvers(elements);
        var json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
        for (var element : elements) {
            if (element instanceof Identifiable i && i.id() != null) byId.putIfAbsent(i.id(), element);
            if (element instanceof UseCaseEntity u && u.scenarios() != null) {
                for (var s : u.scenarios()) {
                    var proof = new Proof(u.id() + "/" + s.id(), u.name() + ": " + (blank(s.name()) ? s.id() : s.name()), outcomes.getOrDefault(u.id() + "/" + s.id(), ScenarioOutcome.PENDING));
                    s.requirementIds().stream().distinct().forEach(id -> scenarios.computeIfAbsent(id, k -> new ArrayList<>()).add(proof));
                }
            }
            pieces(json.valueToTree(element));
        }
    }

    private void pieces(com.fasterxml.jackson.databind.JsonNode node) {
        if (node.isObject() && node.path("id").isTextual() && node.path("name").isTextual()) pieces.putIfAbsent(node.get("id").asText(), node.get("name").asText());
        node.forEach(this::pieces);
    }

    /** How each decision of the model stands. */
    public io.mateu.modux.modeldrivengenerator.application.usecases.model.Decisions decisions() {
        return decisions;
    }

    public Object element(String id) {
        return byId.get(id);
    }

    /** Null when there is no such requirement. */
    public RequirementEntity requirement(String id) {
        return byId.get(id) instanceof RequirementEntity r ? r : null;
    }

    public Set<String> resolvers(String requirementId) {
        return resolvers.getOrDefault(requirementId, Set.of());
    }

    /** Identical evidence to the analysis report, including unexecuted scenarios. */
    public List<Proof> proofs(String requirementId) {
        return List.copyOf(scenarios.getOrDefault(requirementId, List.of()));
    }

    public RequirementState state(RequirementEntity r) {
        return RequirementState.of(!resolvers(r.id()).isEmpty(), !blank(r.evidence()),
                scenarios.getOrDefault(r.id(), List.of()).stream().map(Proof::outcome).toList());
    }

    public String label(RequirementState state) {
        return es ? state.es : state.en;
    }

    String resolvedBy(RequirementEntity r) {
        return resolvers(r.id()).stream().map(this::named).collect(Collectors.joining(", "));
    }

    String provenBy(RequirementEntity r) {
        return scenarios.getOrDefault(r.id(), List.of()).stream().map(p -> text(p.name()) + " (" + switch (p.outcome()) {
            case PASSES -> t("pasa", "passes");
            case FAILS -> "**" + t("falla", "fails") + "**";
            case PENDING -> t("pendiente", "pending");
        } + ")").collect(Collectors.joining(", "));
    }

    /** An element, or what is inside one, by its name and what it is. */
    public String named(String id) {
        var element = byId.get(id);
        return element == null ? text(pieces.getOrDefault(id, id)) : text(Objects.requireNonNullElse(name(element), id)) + " (" + text(kind(element)) + ")";
    }

    /** The name as it is written; empty without one, null when it is not an element. */
    public String plainName(String id) {
        var element = byId.get(id);
        return element == null ? null : Objects.requireNonNullElse(name(element), "");
    }

    /** Whether the model has it. */
    public boolean has(String id) {
        return byId.containsKey(id) || pieces.containsKey(id);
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

    public static String title(RequirementEntity r) {
        return (blank(r.code()) ? "" : text(r.code()) + " · ") + text(r.name());
    }

    public static String text(String value) {
        return TemplateEscapes.markdownText(value == null ? "" : value.strip());
    }

    private String t(String spanish, String english) {
        return es ? spanish : english;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
