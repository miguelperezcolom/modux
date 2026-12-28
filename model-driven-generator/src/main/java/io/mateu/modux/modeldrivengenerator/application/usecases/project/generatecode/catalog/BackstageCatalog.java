package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The catalogue as Backstage entities ({@code docs/backstage/catalog-info.yaml}), for whoever
 * already runs a Backstage: the system ({@code System}), a {@code Component} per service (its
 * owner, the APIs it provides and consumes, what it depends on), an {@code API} per service and
 * kind (OpenAPI for its REST use cases, AsyncAPI for its events, both generated next to it) and a
 * {@code Component} per external system. Derived from the same {@link SystemCatalog}; nothing is
 * written by hand, so an owner the model does not declare is {@code unknown}.
 */
public final class BackstageCatalog {

    /** The owner Backstage requires when the model names none (the scorecard points at it). */
    static final String UNKNOWN_OWNER = "unknown";

    private BackstageCatalog() {
    }

    /**
     * The entities, in order. {@code openApis} and {@code asyncApis} are the services that have
     * each document ({@code docs/openapi/<service>.openapi.yaml}, {@code docs/asyncapi/<service>.asyncapi.yaml}).
     */
    public static List<Map<String, Object>> entities(SystemCatalog catalog, Set<String> openApis, Set<String> asyncApis) {
        return entities(catalog, openApis, asyncApis, Set.of());
    }

    /** The same, knowing the names of the services and external systems on their way out ({@code deprecated}). */
    public static List<Map<String, Object>> entities(SystemCatalog catalog, Set<String> openApis, Set<String> asyncApis, Set<String> deprecated) {
        var system = name(catalog.project());
        var entities = new ArrayList<Map<String, Object>>();
        var owners = new LinkedHashSet<String>();
        catalog.services().forEach(s -> { if (s.owner() != null) owners.add(s.owner()); });
        entities.add(entity("System", system, catalog.project(), null,
                ordered("owner", owners.size() == 1 ? name(owners.iterator().next()) : UNKNOWN_OWNER)));

        for (var service : catalog.services()) {
            var provides = new ArrayList<String>();
            if (openApis.contains(service.name())) provides.add(name(service.name()) + "-openapi");
            if (asyncApis.contains(service.name())) provides.add(name(service.name()) + "-asyncapi");
            var consumes = new LinkedHashSet<String>();
            var dependsOn = new LinkedHashSet<String>();
            for (var d : catalog.dependencies()) {
                if (!"service".equals(d.fromKind()) || !service.name().equals(d.from())) continue;
                switch (d.kind()) {
                    case "calls" -> {
                        if (openApis.contains(d.to())) consumes.add(name(d.to()) + "-openapi");
                        dependsOn.add("component:" + name(d.to()));
                    }
                    case "consumes" -> {
                        if (asyncApis.contains(d.to())) consumes.add(name(d.to()) + "-asyncapi");
                    }
                    case "uses" -> dependsOn.add("component:" + name(d.to()));
                    default -> {
                    }
                }
            }
            var spec = ordered("type", "service", "lifecycle", deprecated.contains(service.name()) ? "deprecated" : "production",
                    "owner", service.owner() == null ? UNKNOWN_OWNER : name(service.owner()), "system", system);
            if (!provides.isEmpty()) spec.put("providesApis", provides);
            if (!consumes.isEmpty()) spec.put("consumesApis", List.copyOf(consumes));
            if (!dependsOn.isEmpty()) spec.put("dependsOn", List.copyOf(dependsOn));
            var tags = service.boundedContexts().stream().map(bc -> tag(bc.name())).filter(t -> !t.isEmpty()).distinct().toList();
            entities.add(entity("Component", name(service.name()), service.name(), service.description(), spec, tags));
        }

        for (var service : catalog.services()) {
            var owner = service.owner() == null ? UNKNOWN_OWNER : name(service.owner());
            if (openApis.contains(service.name())) {
                entities.add(entity("API", name(service.name()) + "-openapi", service.name() + " — REST API",
                        "The use cases " + service.name() + " exposes over REST.",
                        ordered("type", "openapi", "lifecycle", deprecated.contains(service.name()) ? "deprecated" : "production", "owner", owner, "system", system,
                                "definition", Map.of("$text", "../openapi/" + service.name() + ".openapi.yaml"))));
            }
            if (asyncApis.contains(service.name())) {
                entities.add(entity("API", name(service.name()) + "-asyncapi", service.name() + " — events",
                        "The events " + service.name() + " publishes and consumes.",
                        ordered("type", "asyncapi", "lifecycle", deprecated.contains(service.name()) ? "deprecated" : "production", "owner", owner, "system", system,
                                "definition", Map.of("$text", "../asyncapi/" + service.name() + ".asyncapi.yaml"))));
            }
        }

        for (var x : catalog.externalSystems()) {
            entities.add(entity("Component", name(x.name()), x.name(), x.description(),
                    ordered("type", "external-system", "lifecycle", deprecated.contains(x.name()) ? "deprecated" : "production",
                            "owner", x.owner() == null ? UNKNOWN_OWNER : name(x.owner()), "system", system)));
        }
        return entities;
    }

    /** A Backstage entity name: letters, digits and {@code - _ .}, at most 63 characters. */
    static String name(String s) {
        var n = (s == null ? "" : s).strip().replaceAll("[^A-Za-z0-9_.-]+", "-").replaceAll("^[-_.]+|[-_.]+$", "");
        if (n.length() > 63) n = n.substring(0, 63).replaceAll("[-_.]+$", "");
        return n.isEmpty() ? "unnamed" : n;
    }

    /** A Backstage tag: lowercase letters and digits separated by single dashes. */
    static String tag(String s) {
        var t = (s == null ? "" : s).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return t.length() > 63 ? t.substring(0, 63).replaceAll("-$", "") : t;
    }

    private static Map<String, Object> entity(String kind, String name, String title, String description, Map<String, Object> spec) {
        return entity(kind, name, title, description, spec, List.of());
    }

    private static Map<String, Object> entity(String kind, String name, String title, String description,
                                              Map<String, Object> spec, List<String> tags) {
        var metadata = ordered("name", name);
        if (title != null && !title.equals(name)) metadata.put("title", title);
        if (description != null && !description.isBlank()) metadata.put("description", description.strip());
        if (!tags.isEmpty()) metadata.put("tags", tags);
        metadata.put("annotations", Map.of("modux.io/generated", "true"));
        return ordered("apiVersion", "backstage.io/v1alpha1", "kind", kind, "metadata", metadata, "spec", spec);
    }

    private static Map<String, Object> ordered(Object... keysAndValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keysAndValues.length; i += 2) map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return map;
    }
}
