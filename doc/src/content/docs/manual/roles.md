---
title: Roles & Security
description: Role-based access control in Modux
---

A role is who may do something. Modux turns it into the security of the generated services.

## Creating a role

Put an actor on a view of the [graphical editor](/manual/graphical-editor-guide/) and draw a line from it to
each use case it may run, or write `modux/roles/{id}.yaml`:

```yaml
id: role-manager
name: Sales manager
allowedUseCaseIds: [uc-cancel-order]
```

It is the same permission as naming the role in the use case (`allowedRoles: ["Sales manager"]`): what is
said on either side counts. A role is named there by its name, which is the one an identity provider
must send.

**A use case nobody is allowed to run is open to any signed-in caller** (and to anyone at all only if the
use case is declared `publicAccess`, or the model has no roles and no identity provider). As soon as one role
is named, only the named ones may. Both ways of naming a role are checked in the backend, whatever the entry:
the UI, REST, SOAP, gRPC, MCP or the bus.

A use case that also runs on its own — a step of a workflow, a schedule, a subscription, a policy, an
agent — is run by the system identity. When only drawn roles restrict it, the system keeps its access; when
its `allowedRoles` are written by hand, list `SYSTEM` among them.

## Configuration

| Field | Description |
|---|---|
| **Name** | Role name (e.g. `ADMIN`, `BOOKING_MANAGER`, `READ_ONLY`) |
| **Description** | What this role represents |
| **Allowed use cases** | `allowedUseCaseIds`: what it may run |
| **Allowed queries** | `allowedQueryServiceIds`: what it may ask for, through an [API](/manual/apis/) or on a screen |

## What gets generated

- `@PreAuthorize` on each use case that names a role, and a 403 for whoever does not have it.
- The screen that lists a restricted query, or an aggregate whose rows a restricted query answers with, is only in
  the menu of those roles, and gives its rows to nobody else. The options of a field that refers to that aggregate
  from another form are not restricted.
- Without an identity provider in the model, one user per role to try it, whose name and password are the
  role's name in lower case (`salesmanager`). They are not for production.
- With a local Keycloak, its realm with the roles and one user for each.
- `SYSTEM` never gets such a user: it only exists with the password in `MODUX_SYSTEM_PASSWORD`.

## One login without an identity provider

With roles and no identity provider, every service and the UI shell get the model's roles as
scaffold users (the user is the role's name in lower case) and **one login serves the whole
system**: the shell asks for it, and its form login leaves a signed cookie (`MODUX_AUTH`, HMAC
with `MODUX_AUTH_SECRET`) that every service behind the gateway accepts. Agents and `curl` keep
using HTTP Basic. Declare an identity provider for real users.

Nothing here has a known value:

- **`MODUX_AUTH_SECRET`** (at least 32 characters, the same in every service and the gateway) is
  required: without it a service does not start. Only the `local` profile on your machine (not in
  Kubernetes) falls back to a development key. Generation writes a random one into the output's
  `.env` (git-ignored), which `docker compose` and `up.sh` read; `mvn modux:deploy` creates one per
  Kubernetes namespace (and adds it to a Secret created by an older version).
- **Each scaffold user's password** is `MODUX_USER_<ROLE>_PASSWORD` (at least 12 characters, not
  the user name), also generated into `.env`. Under the `local` profile a missing one is generated
  for that run and printed once in the log; anywhere else that user does not exist.
- Repeated failed sign-ins of a user (5 in 15 minutes) are refused with `429` for a while.

## With an identity provider

With an [identity provider](/manual/identity/#what-an-idp-generates) connected to the apps, people
sign in there and the same `MODUX_AUTH` cookie carries their **realm roles**: a realm role named
like a model role (`CLIENTE`) is that role (`ROLE_CLIENTE`) for the use cases, the CRUDs and the
menus. Agents and `curl` send the IdP's JWT instead, read the same way. A local Keycloak comes
generated with one user per role.

## Next steps

- Review the [Architecture Reference](/reference/architecture/) to understand how security fits into the hexagonal architecture
- Configure IAM integration in your [Project](/manual/projects/) settings

## Requests from other sites

The generated API takes HTTP Basic and the system's login cookie and has no CSRF tokens, because
machines call it too. A browser would attach those credentials to requests that another site's
pages make it send. Every generated service, shell and the gateway therefore refuses a
state-changing request (anything but GET, HEAD, OPTIONS, TRACE) that a browser sends for another
site. It tells them apart by `Sec-Fetch-Site`, or `Origin` when that header is missing. Requests
with neither header do not come from a browser page and pass. Origins whose pages may call the API
from a browser go in `MODUX_TRUSTED_ORIGINS` (comma-separated). The login cookie is also
`SameSite=Lax` and `HttpOnly`.
