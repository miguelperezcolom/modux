# A dedicated database for each tenant

Use [tenant-store.yaml](tenant-store.yaml) to generate a protected order command.
It uses one fixed service deployment per PostgreSQL database and synthetic data.
Each deployment runs one of the six portable backends. Choose the database at
deployment time. Never use a request to choose a connection string or an SQL schema.

## Model and run

1. Set the project tenancy strategy to `DATABASE_PER_TENANT`. Keep the flat,
   unclassified command, optimistic locking, idempotency, events, projection and
   saga described in the [durable walkthrough](../../../doc/src/content/docs/manual/portable-runtime-parity.md#generated-postgresql-commands).
2. Add a required string field `tenant`. Clear public access on the command and
   set exactly one scope rule, here `modux-access:sales:orders.place:tenant`.
   Use a new database or an explicitly reviewed migration. The permission rule and
   tenancy mode participate in the durable fingerprint.
3. Generate once. Install the generated SQL in each database using the owner's
   account. Run one instance with `PGDATABASE=palma`, another with
   `PGDATABASE=madrid`. Use lowercase identifiers starting with a letter,
   followed by lowercase letters, digits, underscores or hyphens, at most 63
   characters. Supply the connection settings in the generated README and the
   issuer, audience, gateway public key and permission catalog described in
   [Modux Access](../ACCESS.md). Use separate runtime credentials restricted
   to each database. The test uses a disposable PostgreSQL server as its own
   administrator. It does not provision production database roles.
4. The issuer must sign a string claim `tenantId` containing the database slug.
   Send `"tenant":"tenant:palma"` in the Palma request. The service verifies the
   signature and standard claims locally, then checks the signed tenant against
   its fixed database and the requested scope. The permission can be global
   within that tenant or scoped to `tenant:palma`. A global bit never skips
   the tenant checks. A missing credential returns 401. A valid credential
   with the wrong tenant, scope or permission returns 403 before submission.
   The SQL function checks the request scope against `current_database()` again.
5. Operate the outbox, projection, saga replies, retries, backups and migrations
   separately per tenant. A command ID is unique within a tenant's service.
   Never combine independent tenant event IDs or receipts into a shared stream
   without namespacing them. The standalone relay example assumes a single source.

## Reproduce

After installing both Maven artifacts, run from the repository root with the
same tools as the durable walkthrough. Use a disposable local Docker engine.

```sh
sample/portable/durable/verify.sh --tenants
docker pull postgres:17
sample/portable/durable/evolve.sh --tenants
```

The live suite generates each backend, runs it against two databases and uses
the same order and command IDs in both. It checks denied requests before any
write, the allowed command, a global retry with the same receipt, one completion,
one compensation and separate projections. Evolve creates one tenant database
per service verification. Keep scenarios within one deployment on the same tenant.

## STRIDE review

| Threat | Control and operational boundary |
| --- | --- |
| Spoofing | A trusted issuer signs tenant identity and permissions. Rotate keys and use short token lifetimes. |
| Tampering | The deployment fixes the connection. SQL validates the tenant before looking up an existing receipt. |
| Repudiation | Keep the event and command ledger. Add independent operator and issuer audit records for production. |
| Information disclosure | Use synthetic unclassified fields, separate database roles and isolated downstream destinations. Do not log bearer tokens. |
| Denial of service | Run bounded projection batches. Set per-tenant connection limits and rate limits outside this exercise. |
| Elevation of privilege | Check the signed tenant even with a global grant. Never expose administrative SQL functions as public operations. |
