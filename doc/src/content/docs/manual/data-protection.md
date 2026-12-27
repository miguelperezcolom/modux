---
title: Data Protection by Design
description: Classify model fields, review published contracts and protect pending Spring Boot events.
---

An order service needs an email address to send a receipt. A stock projection needs the order reference, product and quantity. Give the projection its own public contract and leave the email address out. This also keeps it out of retries, replays and copies made by future consumers.

## Review a contract in the editor

1. Open the model fields in the properties panel. Set **Data classification** on each relevant field. Choose `PII` for personal data and `SENSITIVE` for information requiring stricter controls. Unclassified fields and `NONE` receive no automatic finding.
2. On the [domain event](/manual/domain-events/), choose a separate `integrationModelId` for publication. For a standalone integration event, review its `payloadModelId`. Prefer an opaque random reference for routing. Never use an email address or a credential.
3. Run model lint. The `data-protection` rule reports classified fields in published shapes and read models. It follows model references, record value objects and mixins and shows one example per top-level field. A routing field containing classified data produces an error, also when the public contract omits that field. Review the entire field even if the example names just one child.
4. Check the actual mapping and serialized message in a contract test. The rule relies on annotations and declared model references. It cannot infer personal data in custom code, free text, entity references or broker headers. Treat lint errors as a release gate in CI.
5. For each retained copy, record who can read it, its purpose, lifetime, erasure procedure and what happens during a rebuild. A declared `anonymizationStrategy`, including `CRYPTO_SHRED`, documents intent. Implement and test erasure separately.

Generated Java domain and integration event records omit field values from `toString()`. Explicit serialization, custom logs and tracing still need review.

## Encrypt the transactional outbox

In **All fields** for a Spring Boot service, enable both settings and regenerate. The aggregation example uses these settings.

```yaml
outboxEnabled: true
outboxEncryptionEnabled: true
```

Encryption is opt-in. The generator rejects encryption without an outbox. The generated outbox runs outside the `local` profile. A protected service requires a keyring at startup. Set `MODUX_OUTBOX_KEYRING` to the absolute path of a read-only secret file mounted for this service. Keep key material out of the model, repository, environment variables, images and logs.

The JSON file has an active alias and a map of aliases to standard Base64 encodings of 32 independently random bytes each. The placeholder below must be replaced by your secret manager. Use separate keys per service and environment.

```json
{
  "active": "orders-02",
  "keys": {
    "orders-02": "<base64 of 32 random bytes>"
  }
}
```

The generated writer uses JCA AES-256-GCM with a fresh 96-bit random nonce per write and a 128-bit tag. It encrypts the event body and caller together. The `sent_by` column stays null. The authenticated context includes the format version, service ID, table, row ID, destination and key alias. These identifiers, time and approximate size remain observable. Keep destinations free of personal data.

The relay authenticates the batch before publishing. A missing historical key, plaintext row or failed authentication stops delivery and keeps the rows pending. Monitor backlog age, restore the right key or recover the row from a trusted backup, then retry. Never log the body while diagnosing a failure. The relay restores caller identity and sends the original message format.

### Where each deployment finds the keyring

modux never creates these keys. Every generated deployment asks for them and stops when they are missing.

- `docker-compose.yml` and `up.sh` read one variable per service with the absolute path of its file, for example `ORDERS_OUTBOX_KEYRING` for the service `orders`. Set it in the environment or in the git-ignored `.env`. Compose mounts the file read-only. The container runs as user 10001, which needs permission to read it.
- The Kubernetes manifests mount the Secret `<service>-outbox-keyring`. Create it once per namespace with `kubectl create secret generic orders-outbox-keyring --from-file=keyring.json=<file>`. `mvn modux:deploy` checks that it exists before applying anything.
- A manifest of a service without a declared `database` runs the `local` profile, which has no outbox and needs no keyring.

### Rollout and rotation

- Stop new writes, drain the old outbox and stop every old relay before enabling encryption. Follow the same sequence before disabling it, renaming the service ID or changing the table. Older releases may forward ciphertext. Existing backups can contain plaintext.
- To rotate, mount a keyring containing both keys with the old alias active. Restart every instance. Then change the active alias and restart again. Keep the old bytes under their original alias until pending rows and restorable backups no longer require them. Test recovery before retirement.
- Track writes across all instances sharing a key and rotate well before the random-IV invocation limit in [NIST SP 800-38D, section 8.3](https://csrc.nist.gov/pubs/sp/800/38/d/final). The generator does not count writes across replicas.
- Run the generated `OutboxRecoveryTest` with Maven. It uses H2, a simulated broker and temporary keys. Exercise a restore and retry against your own infrastructure before rollout.

### Protection boundary

The outbox protects one database copy. It decrypts **before** sending. Configure authenticated TLS for the broker and database, restrict topic access and encrypt disks and backups. Inventory the event store, inbox, dead-letter queues, read models, logs and headers separately. For confidential data that must stay hidden from broker operators, remove it from the contract or agree on application-level encryption with every consumer. Outbox key rotation cannot erase a single person's history.

## Protect Kafka values and dead letters

Set `kafkaEncryptionEnabled: true` on each participating Spring Boot service in **All fields** and regenerate. This setting covers the generated Spring Cloud Stream Kafka binder in that service. It applies to every generated binding, including dynamic sends. Use a separate service boundary for external plaintext or CDC inputs. Producers and consumers must agree on this wire format before cutover. Use new topics or drain and migrate existing data. The local profile still requires keys.

Mount a dedicated secret at the path given by `MODUX_WIRE_KEYRING`. Use the JSON structure described above and independent keys for each trust boundary. Producers and authorized consumers share the wire keys. Every holder of a symmetric key can create ciphertext, so keep caller signature verification and broker ACLs enabled. Rotate in two phases as above and retain old keys until **all** retained topics, DLQs and backups no longer need them. Restart applications after changes.

- TLS defaults to SSL. Use `KAFKA_SECURITY_PROTOCOL=SASL_SSL` for SASL over TLS. Startup rejects a plaintext protocol, except under the `local` profile or when `MODUX_WIRE_ALLOW_PLAINTEXT=true` is set without a deployed profile. The generated `docker-compose.yml` and `up.sh` set it for the broker of this machine, and need `MODUX_WIRE_KEYRING` with the absolute path of the keyring. Never set it elsewhere. Restrict binder overrides at deployment and verify listener and certificate settings.
- The per-service Kubernetes manifest mounts the Secret `modux-wire-keyring`, created with `kubectl create secret generic modux-wire-keyring --from-file=keyring.json=<file>`. Supply the address and TLS settings of your own broker. `mvn modux:deploy` refuses these services because the broker it installs has no TLS.
- The Kafka value serializer encrypts serialized bytes and the signed caller header together after signing. The consumer converter restores both before application conversion. The original Kafka record stays encrypted. Authentication binds the version, topic and key alias. A different topic, missing key or malformed value fails closed.
- The DLQ serializer wraps the original bytes under the dead-letter topic and drops headers, including stack traces. This extra layer also protects malformed input. To recover a valid event, open the DLQ layer inside a trusted recovery service, recover the original bytes and restore them to the **original** topic, preserving the original signature inside. Maintain a source-to-DLQ map. Restore application content type from the contract if needed. No automatic replay is performed.
- Topic names, lengths, keys, timestamps and other main-topic headers are visible. Use opaque broker keys and never copy personal data into headers. Application errors may still reach logs. Tombstones, raw Kafka clients, streaming connectors and third-party consumers require separate integration. Set message size limits for the overhead of two Base64 encodings and the extra DLQ envelope.

After packaging the generator, run `generated-quality/kafka/verify.sh` with Docker. It runs a disposable Kafka broker on loopback, uses a temporary keyring, checks application delivery, forces a handler failure and reads raw records from both topics. The broker test uses the local profile and plaintext transport to isolate application-level encryption. Test TLS, certificates and ACLs separately on your cluster.
