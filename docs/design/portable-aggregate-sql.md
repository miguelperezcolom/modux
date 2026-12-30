# Portable aggregate SQL

The six portable profiles share one PostgreSQL command function. This describes its template contract. Exposing a new shape in a model also requires compiler support, a fingerprint covering the full shape and matching HTTP validation.

## Ownership

An order owns its shipping address and lines. A command replaces the whole state under one expected version. The database validates required members, rejects undeclared keys and checks signed 32-bit integers, booleans and nonblank strings. A child collection contains 1–100 records. Each child has a string id of at most 256 characters, unique within that collection. Order matters for command equality. Nesting is one level deep.

A successful command writes one aggregate image, saga and event pair in the same transaction. Compensation restores the previous complete image. Projection replay and history recovery use stored images without consulting today's customer or re-running a rule.

## References

The order holds a customer id. For a new command, the submit function requires a resolved, live customer. A pending initial registration, pending edit, missing customer or compensated initial registration gives an invalid receipt without order writes. An exact retry returns the original receipt even during a later customer edit.

Deploy the target first. Use one PostgreSQL database per trust boundary, compatible tenancy on both sides, READ COMMITTED and the generated mutation functions. In database-per-tenant mode both payloads must identify the current database. Only one hop to an independent root is supported. A completed root remains live through subsequent edits and compensations. Direct deletes or a future delete operation would require separate referential integrity controls.

* Current state uses a row lock with `FOR SHARE` until transaction end. The caller needs target schema usage, read access and PostgreSQL's required UPDATE privilege on at least one target column.
* Event sourcing uses the shared form of the target stream writer's advisory lock and calls `rehydrate`. The caller needs access to the target function and its underlying stream and checkpoint data. A lost write cache cannot hide a valid customer.

These checks assume trusted, co-located services with the required database access. Across independent stores or security boundaries, obtain confirmation through a saga.

## Verification

Run `mvn -f model-driven-generator/pom.xml test -Pe2e -Dtest=PortableNestedSqlTest` with Docker. With Docker 29 and an older docker-java client, add `-Dapi.version=1.44`. The PostgreSQL 17 test exercises all four combinations of source and target persistence and uses a second connection to check that a target edit waits for the reference check to commit.
