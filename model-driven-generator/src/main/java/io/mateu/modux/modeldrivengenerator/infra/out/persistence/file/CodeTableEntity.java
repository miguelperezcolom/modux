package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * A code table (X-03): a list of codes a business configures — room features, reasons, sources,
 * markets — in one entry instead of an aggregate, its model and its use cases. Every code table has
 * {@code code}, {@code description}, {@code active} and {@code sequence} (plus {@code scopeId} when
 * scoped), and the extra {@code fields} it declares. It generates a table with a unique code (per
 * scope), its CRUD screen and a list-of-values endpoint {@code GET /lov/{name}}, with no domain events
 * or use-case files of its own. A field references one with {@code referenceAggregateId: <its id>}.
 */
public record CodeTableEntity(
        String id,
        String name,
        /** The bounded context it belongs to. */
        String boundedContextId,
        /** Optional human title for the screen and the menu; falls back to the name. */
        String title,
        /** Free-text description — shown on hover in the editor. */
        String description,
        /** When true, codes are unique per {@code scopeId} (a property, a company) instead of globally. */
        Boolean scoped,
        /** Columns beyond the standard ones (a colour, a flag, a reference to another table). */
        List<ModelFieldEntity> fields,
        /** Shared field sets (see {@link ModelEntity#mixinModelIds()}) its rows also have. */
        List<String> mixinModelIds,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /**
         * When true, the description is translatable (X-20): each code gets its translations (language,
         * description) edited in its form, and the list of values answers in the caller's language.
         */
        Boolean translatable
) implements Identifiable {

    /** Backward-compatible constructor (pre-X-20 callers). */
    public CodeTableEntity(String id, String name, String boundedContextId, String title, String description,
                           Boolean scoped, List<ModelFieldEntity> fields, List<String> mixinModelIds, String projectId) {
        this(id, name, boundedContextId, title, description, scoped, fields, mixinModelIds, projectId, null);
    }

    public List<ModelFieldEntity> fields() {
        return fields != null ? fields : List.of();
    }

    public List<String> mixinModelIds() {
        return mixinModelIds != null ? mixinModelIds : List.of();
    }
}
