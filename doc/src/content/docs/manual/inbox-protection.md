---
title: Protect ordered inboxes
description: Keep early deliveries encrypted while Spring Boot subscriptions wait for a missing sequence number.
---

An ordered subscription can receive shipment 3 before shipment 2. Until the gap closes, the service keeps the body of shipment 3 in `modux_inbox_held`. A copy that waits for hours needs its own protection even when the producer already encrypts its outbox.

## Enable protection

Regenerate the Spring Boot service and configure every replica with two read-only files mounted by your secret manager. Use separate, independently random secrets for each service, environment and purpose. Keep secret values outside the model, repository, environment variables and logs.

| Environment variable | File contents |
| --- | --- |
| `MODUX_INBOX_KEYRING` | A JSON keyring with an active alias and a map of aliases to standard Base64 encodings of 32 random bytes each. The format is the same as the [outbox keyring](/manual/data-protection/). Use independent keys. |
| `MODUX_INBOX_INDEX` | A single standard Base64 encoding of a separate, stable 32-byte random key for HMAC-SHA-256. |

The variables contain file paths. Both default to `disabled` to preserve existing deployments. Supply both paths to enable protection. A missing file, invalid key or unknown active alias prevents startup. Enforce the presence of both settings in deployment policy. The generated service reads the files on startup.

With protection enabled, the generated inbox does the following.

- It stores a keyed pseudonym of the ordering value in both the cursor and held tables. Matching values remain linkable within a subscription. Choose opaque identifiers and minimize access to these tables.
- It encrypts the held payload using AES-256-GCM. The authenticated context binds the service, module, subscription, ordering token, sequence, message ID, format, key alias and table.
- It authenticates held data before invoking the handler. Authentication failures leave the row pending. The scheduler reports an error and retries the affected stream without using the ordinary handler timeout to skip that row. Restore the correct keys or recover the row from a trusted backup.
- It excludes ordering values and exception messages from inbox logs and stores only the exception type when a handler repeatedly fails. Review application handlers and external tracing independently.

The ordinary deduplication table stores hashes and timestamps. It never needs a payload for an unordered message. Subscription names, message hashes, sequence numbers, timestamps, approximate body lengths and cursor progression remain visible. Database permissions and integrity controls must protect that metadata. Broker copies, dead-letter queues and handler side effects need separate controls.

## Rollout and recovery

1. Start with empty ordering tables or prepare a controlled offline migration. Stop producers, drain pending deliveries and review held rows marked with errors. Stop all replicas before changing formats. A drained queue can still have live cursors.
2. Preserve each cursor's last sequence number. For existing streams, reindex the original ordering values with the generated `InboxProtection.orderKey` in a trusted migration in the same Java package. Rebuild any retained held rows under the corresponding authenticated context. There is no automatic conversion. Never reset a live cursor simply to enable protection.
3. Restart replicas with consistent configuration. On first ordered use for each subscription the service checks existing cursor prefixes. A changed index key or incompatible format stops processing. This check cannot coordinate concurrent deployments with different settings.
4. To rotate content keys, first deploy the complete keyring to all replicas with the old alias still active. Then switch the active alias and restart again. Keep previous keys available for held rows, including failed rows, and restorable backups. Follow the [outbox invocation limits](/manual/data-protection/#rollout-and-rotation).
5. Preserve the index key independently of content rotation. Replacing it, changing service or module identity, or disabling protection requires a coordinated migration using the original ordering values. Keep a tested recovery source for those values. An HMAC alone cannot recover them.

Run the generated `InboxProtectionTest` in the subscribing module. Before production rollout, also test ordered recovery, delayed redelivery and restoration with your database and secret manager.
