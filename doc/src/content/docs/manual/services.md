---
title: Services
description: Configuring microservices in Modux
---

A **Service** represents a deployable microservice within your project. By default each service compiles to a Spring Boot application with its own `pom.xml`, configuration and infrastructure settings. An experimental service profile can select a different HTTP runtime.

## Creating a service

Add `modux/services/{id}.yaml` with the modules it deploys (`moduleIds`) and its `port`, and list the id in the project's `serviceIds`. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

## Generation target

Set `targetProfile` on a service to describe the language and framework shared by its deployed
modules. Existing services and the implicit service use `java-spring-boot` when the field is absent.

```yaml
id: checkout
name: Checkout
targetProfile: java-spring-boot
moduleIds: [orders-main, pricing-main]
port: 8080
```

Spring Boot is the default. Six experimental profiles generate standalone loopback HTTP services.

| Profile | Build and run |
| --- | --- |
| `java-quarkus` | JDK 21, Maven, then `java -jar target/quarkus-app/quarkus-run.jar` |
| `java-micronaut` | JDK 21, Maven, then `java -jar target/service.jar` with its lib directory |
| `csharp-aspnetcore` | .NET 10 SDK, `dotnet run --project Service.csproj` |
| `rust-axum` | Rust and Cargo, `cargo run` |
| `python-fastapi` | Install requirements in a Python 3.12 environment, then `python main.py` |
| `typescript-fastify` | Node 22+, `npm install && npm run build && npm start` |

Inspect the deployment with [`mvn modux:targets`](/reference/maven-plugin/#goal-targets).
See [Portable Runtime Parity](/manual/portable-runtime-parity/) for a runnable example,
tested capabilities, dependencies and limits. A service selects one profile for all its
modules. Use separate services if you need different runtimes.

The [generated PostgreSQL command](/manual/portable-runtime-parity/#generated-postgresql-commands) supports a versioned aggregate, outbox, projection and compensating saga on all six profiles.
Each stateless portable POST operation has one mapping or custom step. All six profiles accept
explicitly public operations. FastAPI and Fastify also support a single
[Modux Access permission](/manual/portable-runtime-parity/#scoped-permissions).
Generation checks profile capabilities even with `-Dmodux.skipChecks=true`.
Keep the operation on a compatible backend if its policy is unsupported.
Never make a protected operation public just to change its runtime.

For mixed projects use `-Dmodux.sourceOnly=true`. Portable builds omit shared Spring
infrastructure, UI shells, automatic deployment and test reporting. Use a separate output
directory when experimenting with an existing Spring system. Full regeneration cleans
obsolete generated sources. Developer-owned hook files survive profile changes.

## Configuration

The following settings describe Spring Boot generation. For experimental profiles,
check the [portable contract](/manual/portable-runtime-parity/#operation-contract)
before adding deployment, persistence or integration settings.

### Basic

| Field | Description |
|---|---|
| **Name** | Service name (used as Maven module name and artifact ID) |
| **Port** | HTTP port (default: `8080`) |
| **Context path** | Base URL path (e.g. `/api`) |
| **Modules** | The [modules](/manual/modules/#modules) this service deploys — the only link between topology and content |

### Deployment

| Field | Description |
|---|---|
| **Docker image** | Docker image name for this service |
| **Replicas** | Default number of Kubernetes replicas |
| **HPA** | Enable Horizontal Pod Autoscaler |
| **Liveness probe** | Path and settings for liveness health check |
| **Readiness probe** | Path and settings for readiness health check |
| **Startup probe** | Path and settings for startup health check |

### Resilience

| Field | Description |
|---|---|
| **Circuit breaker** | Enable circuit breaker on outgoing calls |
| **Timeouts** | Connection, read, and write timeout settings |

### Database

| Field | Description |
|---|---|
| **Migration tool** | `FLYWAY` or `LIQUIBASE` |
| **Outbox pattern** | Enable transactional outbox for reliable messaging |
| **Outbox encryption** | [Protect pending events and caller identity](/manual/data-protection/) in Spring Boot |

### Integration

| Field | Description |
|---|---|
| **BFF** | Add a Backend-for-Frontend layer to this service |
| **ACL** | Add an Anti-Corruption Layer for external integrations |

### The pacts of those who call it

`consumerPactsFrom` says where they are: a folder next to the model (`pacts`) or the address of a Pact
Broker (its token, in `PACT_BROKER_TOKEN`). The service gets a `PactProviderTest` that starts it with its in-memory
database, makes every call of the pacts that name it as their provider, and fails saying what is
missing. The data each call needs goes in `PactStates`, which is yours: one method per state, created
once. Who may call is not checked there: the test lets everybody in.

Choosing a local folder makes verification mandatory. Generation reads its top-level `.json`
files and requires at least one whose `provider.name` exactly matches the service name. Files
for other providers can share the folder, and so can pacts that hold only messages: they are left
out with a warning and do not count as that one. Every other matching pact must name a consumer and contain
a nonempty `interactions` array. Every interaction needs a nonblank HTTP method and path in
`request` and an integer `response.status` from 100 to 599. The generator checks all matching
files before copying any of them. The generated test also fails if Pact finds nothing to verify.

Use a Pact Broker URL if consumers may publish their first contracts later. Broker verification
continues to tolerate an empty result. Leave `consumerPactsFrom` unset to omit provider verification.

## What gets generated

For each Spring Boot service, Modux generates the following files.

- `pom.xml` with all required dependencies
- Main `Application.java` class
- `application.yaml` with Spring Boot, JPA, and Kafka configuration
- Docker and Kubernetes manifests (if enabled)
- Database migration scripts skeleton

## Next steps

Create a [Bounded Context](/manual/modules/) and deploy its main module in your service. In Spring Boot services, each deployed module becomes a Maven submodule of the service's reactor.
