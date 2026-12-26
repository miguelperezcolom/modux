package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * A feature switch (X-06): a function, parameter or setting the business turns on, off or sets per
 * level (the whole system, a group of units, a unit of the project's scope, a user) without a
 * release. Rules read it as {@code feature('deposits')} (invariants, preconditions, guards,
 * counters); a field shows or requires itself by it ({@code visibleWhen}, {@code requiredWhen}).
 * Its values are rows of the context's FeatureSetting table, edited on its own screen; the most
 * specific level that has one wins (user → unit → group → global), else {@code defaultValue}.
 */
public record FeatureSwitchEntity(
        String id,
        /** The key rules use ({@code deposits}, {@code maxNightsPerBooking}). */
        String name,
        /** The bounded context whose rules and screens read it (its settings live there). */
        String boundedContextId,
        /** {@code bool} (default), {@code string}, {@code integer} or {@code choice} (one of {@code values}). */
        String type,
        /** The value when no level sets one ({@code false}, {@code 0}, empty). */
        String defaultValue,
        /** The values a {@code choice} accepts. */
        List<String> values,
        /** The levels that may set it: GLOBAL, GROUP, UNIT, USER (default: all). */
        List<String> levels,
        /** How switches are grouped on the settings screen and in documentation ({@code Billing}). */
        String category,
        /** What it does, for the people who set it. */
        String description,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {

    public static final List<String> LEVELS = List.of("USER", "UNIT", "GROUP", "GLOBAL");

    public List<String> values() {
        return values != null ? values : List.of();
    }

    public List<String> levels() {
        return levels == null || levels.isEmpty() ? LEVELS
                : levels.stream().map(l -> l == null ? "" : l.trim().toUpperCase()).filter(LEVELS::contains).toList();
    }

    /** bool, string, integer or choice. */
    public String typeOrDefault() {
        var t = type == null ? "" : type.trim().toLowerCase();
        return switch (t) {
            case "string", "text" -> "string";
            case "integer", "int", "number" -> "integer";
            case "choice", "enum" -> "choice";
            default -> "bool";
        };
    }
}
