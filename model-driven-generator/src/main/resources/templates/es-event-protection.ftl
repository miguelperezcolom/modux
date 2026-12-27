package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Protect both typed events and the saved-state fallback. Never decrypt in a managed JPA entity. */
@Component
public final class ${aggregate.name}EventProtection {
    private static final java.util.regex.Pattern SUBJECT = java.util.regex.Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    private final DataKeyring keys;
    private final Path subjects;

    public ${aggregate.name}EventProtection(String mode, String keyring) {
        this(mode, keyring, "");
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ${aggregate.name}EventProtection(
            @Value("${r"${modux.event-store.aggregates."}${module.slug}.${aggregate.name?lower_case}${r".mode:${modux.event-store.mode:plain}}"}") String mode,
            @Value("${r"${modux.event-store.keyring:}"}") String keyring,
            @Value("${r"${modux.event-store.aggregates."}${module.slug}.${aggregate.name?lower_case}${r".subject-directory:}"}") String directory) {
        if ("subject".equals(mode)) {
            subjects = Path.of(directory);
            if (!subjects.isAbsolute() || !Files.isDirectory(subjects, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("Missing event store subject directory");
            }
            keys = null;
        } else if (directory.isBlank() && "encrypted".equals(mode)) {
            keys = new DataKeyring(keyring, "event store");
            subjects = null;
        } else if (directory.isBlank() && "plain".equals(mode) && keyring.isBlank()) {
            keys = null;
            subjects = null;
        } else {
            throw new IllegalStateException("Invalid event store protection configuration");
        }
    }

    /** The external key manager owns all material. Reopen on every operation, never create or cache a key. */
    private DataKeyring keyring(String id) {
        if (subjects == null) return keys;
        try {
            String subject = id;
            // Generated numeric aggregate IDs require an explicit, pre-provisioned 1:1 mapping.
            if (id != null && id.matches("[1-9][0-9]{0,18}")) {
                Path mapping = subjects.resolve("aggregate-" + id + ".subject");
                if (!Files.isRegularFile(mapping, LinkOption.NOFOLLOW_LINKS)) throw new IllegalArgumentException();
                try (var input = Files.newInputStream(mapping, LinkOption.NOFOLLOW_LINKS)) {
                    var bytes = input.readNBytes(39);
                    if (bytes.length > 38) throw new IllegalArgumentException();
                    subject = java.nio.charset.StandardCharsets.US_ASCII.decode(java.nio.ByteBuffer.wrap(bytes)).toString().strip();
                }
            }
            if (subject == null || !SUBJECT.matcher(subject).matches()) throw new IllegalArgumentException();
            Path file = subjects.resolve(subject + ".json");
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IllegalArgumentException();
            return new DataKeyring(file.toString(), "subject", LinkOption.NOFOLLOW_LINKS);
        } catch (java.io.IOException | RuntimeException unavailable) {
            throw new IllegalStateException("Subject key unavailable");
        }
    }

    private Object[] context(${aggregate.name}EventEntity row) {
        return new Object[] {subjects == null ? "event-store" : "subject-event-store", "${jstr(service.id)}", "${jstr(module.slug)}", "${jstr(aggregate.name)}",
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
        var ring = keyring(row.getAggregateId());
        if (ring == null) return row;
        return copy(row, ring.seal(context(row), row.getPayload(), row.getRecordedBy()), null);
    }

    public ${aggregate.name}EventEntity open(${aggregate.name}EventEntity row) {
        var ring = keyring(row.getAggregateId());
        if (ring == null) {
            if (row.getPayload() != null && row.getPayload().startsWith(DataKeyring.PREFIX)) {
                throw new IllegalStateException("Encrypted history requires modux.event-store.mode=encrypted");
            }
            return row;
        }
        if (row.getRecordedBy() != null) throw new IllegalStateException("Unexpected actor on protected event");
        var fields = ring.open(context(row), row.getPayload());
        return copy(row, fields[0], fields[1]);
    }

    /** Authenticate after scope checks. Keep the protected actor and state out of the history UI. */
    public ${aggregate.name}EventEntity forDisplay(${aggregate.name}EventEntity row) {
        var verified = open(row);
        return keys == null && subjects == null ? verified : copy(verified, null, null);
    }

<#include "data-keyring.ftl">
}
