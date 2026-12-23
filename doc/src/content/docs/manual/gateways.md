---
title: Gateways
description: External service integrations in Modux
---

A **Gateway** defines how your service calls an external system — another microservice, a third-party API, or any HTTP/gRPC endpoint. Gateways are the outbound ports for external communication.

## Creating a gateway

Add `modux/gateways/{id}.yaml` and list the id in its service's `gatewayIds`. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

## Configuration

### Basic

| Field | Description |
|---|---|
| **Name** | Gateway name (PascalCase, e.g. `PaymentGateway`) |
| **Base URL** | Base URL of the external HTTP service (can use environment variables) |

### Resilience

| Field | Description |
|---|---|
| **Timeout** | Total request timeout |
| **Connection timeout** | Time to establish a connection |
| **Read timeout** | Time to wait for a response |
| **Circuit breaker** | Enable circuit breaker pattern (fail fast when the downstream is unhealthy) |
| **Retry policy** | Max retries and backoff strategy |
| **Rate limiting** | Max calls per time window |

### Security

| Field | Description |
|---|---|
| **Auth type** | `None`, `Basic`, `ApiKey`, `BearerToken`, or `OAuth2ClientCredentials` |
| **Credentials** | API key header name, bearer token, basic credentials or OAuth2 token URL & scopes, as required by the auth type |

### Operations

Each gateway exposes one or more operations:

| Field | Description |
|---|---|
| **Name** | Operation name (e.g. `chargeCard`) |
| **Method** | HTTP method: `GET`, `POST`, `PUT`, `DELETE`, `PATCH` |
| **Path** | URL path relative to base URL (may contain `{placeholders}`) |
| **Input model** | Model describing the request body |
| **Output model** | Model describing the response body |
| **Parameters** | Path / query / header / cookie parameters (name, location, type, required) |
| **Timeout** | Per-operation timeout override |

Parameters are editable as a list on each operation. They become typed method arguments on the generated adapter and are bound automatically: path placeholders and query parameters are expanded into the URL, header parameters are set as request headers, and cookie parameters are added to the `Cookie` header.

## What gets generated

For a `PaymentGateway` with a `chargeCard` operation:

- `application/out/PaymentGatewayGateway.java` — the gateway interface (port); each operation is a typed method that returns its response-model DTO
- `infra/out/gateway/PaymentGatewayGatewayImpl.java` — a `RestTemplate`-based adapter that builds the request body from the typed arguments, applies auth and parameter binding, calls the endpoint and returns the deserialized response. It includes an `authHeaders()` helper driven by the gateway's auth type
- `application/out/gateway/dto/*.java` — a typed record per request/response model

The generated method bodies are runnable out of the box. **Credentials never live in the model or
the code**: the adapter reads them from configuration, `modux.gateway.{gateway}.*` — or the
environment, `MODUX_GATEWAY_{GATEWAY}_*` — with `{gateway}` the gateway's name in lower case, letters
and digits only:

| Auth type | Settings |
|---|---|
| `ApiKey` | `api-key`, sent in the model's `authApiKeyHeaderName` |
| `BearerToken` | `bearer-token` |
| `Basic` | `username`, `password` |
| `OAuth2ClientCredentials` | `client-id`, `client-secret`; `token-url` and `scopes` default to the model's; `client-auth`: `basic` (default) or `body` |

With OAuth2 the adapter asks for a token, reuses it and asks again a minute before it expires. Any
auth type also sends `api-key` in `authApiKeyHeaderName` when both are set (an application key next to
the token, as some hotel PMS APIs want), and fixed headers from `modux.gateway.{gateway}.headers`
(every call) and `.token-headers` (the token request):

```yaml
modux:
  gateway:
    pms:
      client-id: ${PMS_CLIENT_ID}
      client-secret: ${PMS_CLIENT_SECRET}
      api-key: ${PMS_APP_KEY}
      token-headers:
        accountId: ${PMS_ACCOUNT_ID}
```

## Importing from OpenAPI

The quickest way to create a gateway for a third-party API is to [import its OpenAPI spec](/manual/importers/) — Modux derives the gateway, its operations, typed models, authentication and parameters automatically.

## Anti-Corruption Layer

When you call a third-party API whose model differs from your domain, the gateway adapter is the natural place for an **Anti-Corruption Layer**: keep the gateway's DTOs separate from your domain model and translate between them in the adapter (optionally with [Model Mappings](/manual/model-mappings/)), so external changes don't leak into your domain.

## API proxies and their cache

A **proxy** (`proxyApis/`) fronts a published API for outside consumers. When the API is
implemented by a deployed service, the system's API gateway routes the proxy's public path
(`path`, by default `/public/{proxy}`) to it, and `cacheTtlSeconds` gives it a cache with one
number:

```yaml
id: proxy-agenda
name: Agenda
targetApiId: api-crud-concierto
cacheTtlSeconds: 60
```

Successful anonymous `GET`s are served from the gateway's memory for that long (`X-Cache: HIT` or
`MISS` on every answer), kept apart by language, `Accept` and scope. A request that carries
credentials (`Authorization`, a cookie, a service's identity) is never cached (`X-Cache: BYPASS`),
nor is an answer marked private or no-store, or one that sets a cookie. So an answer is never served
to someone it was not given to, and a proxy of an API that needs credentials is in effect not
cached. A shared cache (Redis, a CDN) is a deployment decision, not the model's.

## Next steps

- Use [Sagas](/manual/sagas/) to coordinate calls across multiple gateways
- Import an existing API with the [OpenAPI importer](/manual/importers/)

## Test doubles

Every gateway gets a **test double** generated from what the model already says about it, in
`doubles/` next to the generated services:

- `doubles/mappings/{gateway}.json` — WireMock mappings that demand what the real system would
  (the OAuth2 client-credentials flow: a token endpoint, then `Authorization: Bearer <that
  token>`; the API-key header) and answer each operation with a **sample of its output model**
  (201 for a POST, 200 otherwise);
- `doubles/gateways.json` — the gateway configuration that points the services at a double
  running as `doubles:8080` (each gateway under `/{gateway}`, the base URL's path kept), to merge
  into `SPRING_APPLICATION_JSON`.

A sample is enough to wire things up; a test usually needs a **specific answer** or a
**failure**. Declare them on the gateway — first declared wins, all before the sample:

```yaml
testDouble:
  - {operation: upsertContact, whenBodyContains: falla, status: 503, body: CRM no disponible}
  - {operation: upsertContact, status: 201, body: '{"id": "003E2E000001", "success": true, "created": true}'}
```

`whenPathContains` matches the request path — anywhere in it, so with two path parameters
(`/hotels/{hotel}/reservations/{id}`) the one that carries it is enough (`OP-E2E-FALLA`);
`whenBodyContains` matches its body; `whenQueryIs: corporateIds=8`, one query parameter. The double also demands the header parameters the spec makes
required (`x-hotelid`), as the real system would. A
`body` is JSON or text, and WireMock templating works in it
(`"locator": "{{request.pathSegments.[2]}}"`).

Run it with the WireMock image, mounting `doubles/` as its root:

```bash
docker run --rm -p 9090:8080 -v "$PWD/generated/doubles:/home/wiremock" wiremock/wiremock --global-response-templating
```

## Consumer contract tests

Each gateway adapter also gets a **contract test**, `<Gateway>GatewayContractTest` in the module that
holds the adapter (`src/test/java/.../infra/out/gateway/`). It starts the gateway's double
in-process (WireMock, the mappings copied to `src/test/resources/contract/{gateway}/`), points the
adapter — the generated class itself, with the RestTemplate the application builds — at it, and
calls **every operation** with sample arguments:

- the request must be what the double expects: method, path, the token flow and the
  `Authorization`/API-key headers the spec demands;
- the answer must read into the adapter's DTOs (a type that no longer fits fails here).

Both sides come from the same model, so the test catches what the generator or a model change
breaks — a path, an auth setting, a DTO type — in `mvn test`, before any environment. The
declared `testDouble` behaviours stay out of its way: the sample arguments don't match their
conditions, so each operation gets the default sample answer.

## Pact files

That test says the adapter and the double agree. Whether the **real** system does is for its owners to
check, and `docs/pacts/{gateway}.json` is what to hand them: a [Pact](https://docs.pact.io/) file
(specification 3) with each operation, the call as the adapter makes it and the fields it reads from
the answer. Values are examples; the types are what has to hold. It carries no credentials.

They verify it with any Pact tool, for instance against a running copy of their system:

```bash
docker run --rm --network host -e PACT_DO_NOT_TRACK=true -v "$PWD:/pacts" pactfoundation/pact-cli \
  verify /pacts/crm.json --provider-base-url http://localhost:9090
```

Each operation asks for the state `{operation} can be answered`: the data that has to exist for it.

The other way round, the pacts other teams write against your services, is
[`consumerPactsFrom`](/manual/services/#the-pacts-of-those-who-call-it).
