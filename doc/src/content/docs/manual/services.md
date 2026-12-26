---
title: Services
description: Configuring microservices in Modux
---

A **Service** represents a deployable microservice within your project. Each service compiles to its own Spring Boot application with its own `pom.xml`, configuration, and infrastructure settings.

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

This build generates **Java with Spring Boot**. The names `java-quarkus`, `java-micronaut`,
`csharp-aspnetcore` and `rust-axum` are reserved for planning. Their generators are unavailable.
A misspelled or blank value is unknown. Both unavailable and unknown targets cause a
`service-target` validation error. Generation checks the entire selected deployment before
writing any project files, including in source-only mode and with `-Dmodux.skipChecks=true`.

Inspect the service and module assignments with [`mvn modux:targets`](/reference/maven-plugin/#goal-targets).
The profile selects the service runtime. Keep domain names and packaging independent of that choice.

## Configuration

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

## What gets generated

For each service, Modux generates:

- `pom.xml` with all required dependencies
- Main `Application.java` class
- `application.yaml` with Spring Boot, JPA, and Kafka configuration
- Docker and Kubernetes manifests (if enabled)
- Database migration scripts skeleton

## Next steps

Create a [Bounded Context](/manual/modules/) and deploy its main module in your service. Each deployed module becomes a Maven submodule of the service's reactor.
