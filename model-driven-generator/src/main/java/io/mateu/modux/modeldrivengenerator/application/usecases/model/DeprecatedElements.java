package io.mateu.modux.modeldrivengenerator.application.usecases.model;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ElementState;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/**
 * What is on its way out ({@code state: DEPRECATED}, docs/design/element-state.md), with what is
 * inside of it. It is generated as always; what stays and still uses it is told.
 */
public final class DeprecatedElements {

    private final List<Object> elements;
    private final Set<String> ids = new HashSet<>();

    public DeprecatedElements(Collection<?> elements) {
        this.elements = List.copyOf(elements);
        this.elements.stream().filter(e -> saysSo(e)).forEach(e -> ids.add(FutureElements.idOf(e)));
        for (var before = -1; !ids.isEmpty() && before != ids.size(); ) {
            before = ids.size();
            for (var e : this.elements) {
                if (FutureElements.ownedBy(e, ids)) ids.add(FutureElements.idOf(e));
                if (ids.contains(FutureElements.idOf(e))) ids.addAll(FutureElements.inside(e));
            }
        }
    }

    /** Marked, or with the day it is withdrawn. */
    private static boolean saysSo(Object e) {
        var state = FutureElements.read(e, "state");
        return state == ElementState.DEPRECATED || state == null && !sunsetOf(e).isEmpty();
    }

    /** The day an element is withdrawn, as it is written; empty when nobody said. */
    public static String sunsetOf(Object e) {
        return FutureElements.read(e, "sunsetDate") instanceof String date ? date.trim() : "";
    }

    public Set<String> ids() {
        return Set.copyOf(ids);
    }

    public List<FutureElements.Planned> told() {
        return FutureElements.told(elements.stream().filter(e -> ids.contains(FutureElements.idOf(e))).toList());
    }

    /** What stays and uses something that goes. Listing it or writing about it is not using it. */
    public List<FutureElements.Need> uses() {
        var out = new LinkedHashMap<String, FutureElements.Need>();
        if (ids.isEmpty()) return List.of();
        var names = new java.util.HashMap<String, String>();
        elements.forEach(e -> names.put(FutureElements.idOf(e), FutureElements.read(e, "name") instanceof String n && !n.isBlank() ? n : FutureElements.idOf(e)));
        for (var e : elements) {
            var id = FutureElements.idOf(e);
            if (ids.contains(id)) continue;
            for (var r : CatalogReflection.references(e)) {
                if (ids.contains(r.id()) && !FutureElements.onlyMentions(e, r.path())) out.putIfAbsent(id + " " + r.id(),
                        new FutureElements.Need(e.getClass().getSimpleName(), id, names.get(id), r.path(), r.id(), names.getOrDefault(r.id(), r.id())));
            }
        }
        return List.copyOf(out.values());
    }
}
