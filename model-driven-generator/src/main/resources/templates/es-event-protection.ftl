package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Protect both typed events and the saved-state fallback. Never decrypt in a managed JPA entity. */
@Component
public final class ${aggregate.name}EventProtection {
    private final DataKeyring keys;

    public ${aggregate.name}EventProtection(
            @Value("${r"${modux.event-store.mode:plain}"}") String mode,
            @Value("${r"${modux.event-store.keyring:}"}") String keyring) {
        if ("encrypted".equals(mode)) {
            keys = new DataKeyring(keyring, "event store");
        } else if ("plain".equals(mode) && keyring.isBlank()) {
            keys = null;
        } else {
            throw new IllegalStateException("Invalid event store protection configuration");
        }
    }

    private Object[] context(${aggregate.name}EventEntity row) {
        return new Object[] {"event-store", "${jstr(service.id)}", "${jstr(module.slug)}", "${jstr(aggregate.name)}",
                row.getAggregateId(), row.getSequenceNumber(), row.getEventType(),
                java.util.Objects.toString(row.getOccurredAt(), null)};
    }

    private ${aggregate.name}EventEntity copy(${aggregate.name}EventEntity row, String payload, String actor) {
        return new ${aggregate.name}EventEntity(row.getId(), row.getAggregateId(), row.getSequenceNumber(),
                row.getEventType(), payload, row.getOccurredAt(), actor);
    }

    public ${aggregate.name}EventEntity protect(${aggregate.name}EventEntity row) {
        if (row.getPayload() == null || row.getPayload().startsWith(DataKeyring.PREFIX)) {
            throw new IllegalStateException("Expected a serialized event");
        }
        if (keys == null) return row;
        return copy(row, keys.seal(context(row), row.getPayload(), row.getRecordedBy()), null);
    }

    public ${aggregate.name}EventEntity open(${aggregate.name}EventEntity row) {
        if (keys == null) {
            if (row.getPayload() != null && row.getPayload().startsWith(DataKeyring.PREFIX)) {
                throw new IllegalStateException("Encrypted history requires modux.event-store.mode=encrypted");
            }
            return row;
        }
        if (row.getRecordedBy() != null) throw new IllegalStateException("Unexpected actor on protected event");
        var fields = keys.open(context(row), row.getPayload());
        return copy(row, fields[0], fields[1]);
    }

    /** Authenticate after scope checks. Keep the protected actor and state out of the history UI. */
    public ${aggregate.name}EventEntity forDisplay(${aggregate.name}EventEntity row) {
        var verified = open(row);
        return keys == null ? verified : copy(verified, null, null);
    }

<#include "data-keyring.ftl">
}
