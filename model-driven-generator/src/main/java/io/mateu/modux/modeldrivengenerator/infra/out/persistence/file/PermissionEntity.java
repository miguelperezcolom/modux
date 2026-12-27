package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

/**
 * One concrete thing somebody may do in a bounded context: {@code orders.cancel}. Never a role and
 * never a group of actions. Its bit in the token is not here: {@code permissions.lock}, next to the
 * model, gives it one the first time the system is generated and never gives it to another.
 */
@lombok.Builder(toBuilder = true)
public record PermissionEntity(
        String id,
        /** {@code orders.cancel}: lower case, in segments separated by dots. Another name is another permission. */
        String name,
        /** What it lets somebody do, for whoever grants it. */
        String description
) implements Identifiable {
}
