package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/**
 * The dimension every row of the system belongs to (a property, a company, a tenant): the project's
 * {@code scope}. With it, every aggregate table gets the column, the row is stamped with the
 * caller's scope when it is created, and every read and write only reaches rows of the scopes the
 * caller works in. An aggregate opts out (a table shared by all, a chain-level catalogue) by being
 * listed in {@code globalAggregateIds}.
 *
 * @param field the column's field name ({@code propertyId}); when the aggregate's model already has a
 *     field with this name, that field is the column (and the caller may fill it in)
 * @param label how people call it ({@code Property}), for messages and documentation
 * @param claim the token claim holding the scopes a user is granted (default: {@code field}); a list
 *     or a comma-separated text
 * @param header the request header (and cookie, lower-cased) that selects the scope the caller works
 *     in among the granted ones (default {@code X-Scope})
 * @param allScopesRoles roles that see every scope (default: the system identity, SYSTEM / SISTEMA)
 * @param globalAggregateIds aggregates (and read models) that are not scoped: shared by every scope
 * @param values where the list of scopes is kept, for what runs once for each of them: an aggregate and its
 *     field with the scope ({@code Branch}, {@code code}). Without it, {@code modux.scope.values} in the configuration
 * @param grantType with locally managed permissions, the kind of scope they are granted in: with
 *     {@code store}, the row whose field says {@code palma} asks for a grant in {@code store:palma}
 */
@lombok.Builder(toBuilder = true)
public record ScopeEntity(String field, String label, String claim, String header,
                          List<String> allScopesRoles, List<String> globalAggregateIds, ScopeValues values,
                          String grantType) {

    /** The rows that say which scopes there are. */
    public record ScopeValues(String aggregateId, String field) {}

    public ScopeEntity {
        if (allScopesRoles == null) allScopesRoles = List.of();
        if (globalAggregateIds == null) globalAggregateIds = List.of();
    }

    /** The field name, {@code tenantId} when none is given. */
    public String fieldOrDefault() {
        return field == null || field.isBlank() ? "tenantId" : field;
    }
}
