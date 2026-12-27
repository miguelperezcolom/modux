# Concurrent updates on PostgreSQL

Run from the repository root with JDK 21, Maven, OpenSSL and a local Docker daemon.

```sh
mvn -B -f model-driven-generator package -Dtest=OptimisticLockingGenerationTest -Dgpg.skip=true -Dmaven.javadoc.skip=true
generated-quality/postgres/check.sh
```

The check uses the newest executable generator JAR in the module's target directory.
Set `MODUX_JAR` to select a different build. It generates a fresh Lending application
from [optimistic-locking.yaml](../../model-driven-generator/src/test/resources/stores/optimistic-locking.yaml),
packages it, and compiles the probe against the packaged classes and dependencies.
Each run creates a temporary directory under `target` and a disposable PostgreSQL 17
container with a random password and an ephemeral loopback port. The script cleans up
both on exit. The generated application runs Flyway against an empty database.

The probe calls the Spring-managed Member use cases and checks the actual SQL row.

1. Create a member at revision 0. Two transactions edit it with the same revision.
   A barrier after both use case calls, before either outer transaction commits,
   forces both writers past the stale-edit check. Exactly one commit must succeed.
   The other must fail with an optimistic locking exception. The winner's name and revision 1 must persist.
2. Repeat the winning command verbatim. It must raise a business conflict and leave the row unchanged.
3. Flush a fresh edit inside a transaction. Confirm revision 2 is visible via JDBC in that transaction,
   then throw an exception. A fresh read must see the winner at revision 1.

A successful run prints `PASS PostgreSQL` and exits with status zero. This manual check covers
the JPA write path. It does not exercise HTTP status mapping, idempotency keys, event delivery,
upgrades of populated databases or disaster recovery.
