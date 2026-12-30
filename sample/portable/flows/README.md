# A reservation across an EventConductor restart

The [portable PostgreSQL service](../durable/model-driven-store.yaml) accepts a command and records a pending saga. This fixture drives that decision through a separate, persistent EventConductor process. It answers a concrete question. After inventory and invoicing have committed, can a restarted coordinator still accept one payment and reverse the other order in the right sequence?

## Run locally

Use a trusted checkout, JDK 21, Maven, Python 3.12 with venv and Docker with the local socket at `/var/run/docker.sock`. The full matrix also needs Node 22 or newer and npm, .NET 10 and Rust stable with Cargo. From the repository root, install the candidate generator and plugin together. Use a disposable Maven repository when testing an unreleased checkout. For example, on a machine with a POSIX shell:

```sh
export MAVEN_OPTS="-Dmaven.repo.local=$(mktemp -d)"
mvn -B -f model-driven-generator install -DskipTests -Dgpg.skip=true -Dmaven.javadoc.skip=true
mvn -B -f plugin install -DskipTests -Dgpg.skip=true -Dmaven.javadoc.skip=true
sample/portable/flows/verify.sh python-fastapi
sample/portable/flows/verify.sh
```

Pass one or more distinct portable profile IDs to focus the run. With no arguments the test generates and builds all six profiles and expects twelve processes. `PORTABLE_PYTHON` selects the Python interpreter for the test driver. `MODUX_TEST_VERSION` selects an already installed candidate version for both the translator and Maven plugin. The driver installs dependencies in temporary directories, pulls the pinned PostgreSQL 17 image used by the durable suite and removes the disposable database on exit. Maven and language build caches remain.

## What runs where

1. [reservation.yaml](reservation.yaml) is a Modux workflow element. [CompileDefinition.java](CompileDefinition.java) loads it as a `WorkflowEntity` and uses the generator's `EventConductorWorkflowDefinition.of` translator to produce the action topics, dependencies and compensation links. The fixture supplies the definition ID, version and active state. A separate classpath keeps the generator out of the running coordinator.
2. [verify.py](verify.py) reuses the durable suite to run each generated HTTP service on loopback. It sends two synthetic orders twice to each service, reads the committed version-1 `ReservationRequested` events and passes their command IDs to the coordinator. The command ID is both process ID and business key.
3. [Flow.java](Flow.java) starts EventConductor 2.55.0 in embedded mode with JPA and Flyway in a second database. There is no web listener. Real engine dispatch invokes a synthetic worker that records one inventory hold and one invoice of 240 cents per order. A unique constraint on command and action makes each journal entry idempotent. The payment task persists the execution ID, attempt and invocation and leaves the step pending.
4. The first JVM exits. The driver checks the journal and pending order saga, then simulates payment responses while the engine is offline. A new JVM reads the persisted processes and receives the same process creation requests again. It checks task identity and supplies correlated callbacks through EventConductor's update use case.
5. The accepted process reaches `COMPLETED`. A final decline causes EventConductor to dispatch the generated invoice compensation first and the hold compensation second. The test requires `COMPENSATED` and an exact ordered journal with zero net items and cents for that order.
6. Only verified terminal outcomes are passed to `mx_orders.resolve`. The driver repeats each resolution, checks the event count, drains the projection and verifies that the accepted orders alone remain visible.

## Scope of the evidence

This is a finite integration test with synthetic effects. The orchestration, state transitions, persistence, generated services and SQL are real. The driver bridges the outbox and the coordinator without a broker. The worker models inventory and invoices as signed journal entries. The payment answer is a fixture, independent of the order key. All profiles use the same Java coordinator. No external payment, inventory or billing systems are contacted.

The restart is a clean JVM stop at a durable wait. A timeout, an unknown outcome or a failed compensation must leave the order pending for reconciliation. The test fails in those cases. It does not provide production delivery, crash recovery at every transaction boundary, automatic reconciliation, multitenancy or authentication. Keep the public order example on loopback and use synthetic data only.
