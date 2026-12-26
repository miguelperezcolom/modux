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

## People who do not sign in

An actor is also a role, so a system with one has a login. For the person who uses a system that asks nobody
who they are (or its public part), tick **Does not sign in** in the actor's properties, or write `anonymous: true`:

```yaml
id: role-neighbour
name: Neighbour
anonymous: true
allowedUseCaseIds: [uc-say-hello]
```

They are drawn like any other actor, and no role, user or login is generated for them. A use case drawn to them
is public, as with `publicAccess`, unless a role keeps it for itself. A query cannot be public in a system with a
login. `mvn modux:validate` warns when such an actor is drawn to something they will not reach
(`anonymous-actor-shut-out`).

## Configuration

| Field | Description |
|---|---|
| **Name** | Role name (e.g. `ADMIN`, `BOOKING_MANAGER`, `READ_ONLY`) |
| **Description** | What this role represents |
| **Does not sign in** | `anonymous`: `true` for who is not asked who they are |
| **Allowed use cases** | `allowedUseCaseIds`: what it may run |
| **Allowed queries** | `allowedQueryServiceIds`: what it may ask for, through an [API](/manual/apis/) or on a screen |

## What gets generated

- `@PreAuthorize` on each use case that names a role, and a 403 for whoever does not have it.
- The screen that lists a restricted query, or an aggregate whose rows a restricted query answers with, is only in
  the menu of those roles, and gives its rows to nobody else. An aggregate's rows are answered by the queries
  whose operations return its model and by its own CRUD query (`qs-crud-<aggregate>`, or the one its CRUD API
  lists with), so its list, record, edit form and, if it is event-sourced, its history all ask for the same
  roles. So do the choices of a field that refers to that aggregate from another form, and the label
  shown for it there: whoever may not read its rows gets no choices, and sees the id instead of the name.
  The same holds wherever another aggregate's list, record, REST or MCP answer names one of those rows:
  every name goes through one generated class, `application/RowNames`, which shows it only to the
  rows' roles. The system's own work is no exception: it sees names only where SYSTEM is granted
  the query (an agent's grant). A use case that copies a value of a restricted row into another
  aggregate, an event or a notification shows it to whoever may read the copy: that is the model's
  decision, not a read.
- **Reads nobody restricts are open to every signed-in user.** A query that no role lists in
  `allowedQueryServiceIds`, and the CRUD screens of an aggregate whose rows no restricted query answers
  with, can be read by anyone who has signed in, whatever their roles. Restrict the queries that matter:
  once some queries of a system are restricted, `mvn modux:validate` warns about each one that is not
  (`unrestricted-query`). A restricted query must say which model its operations return
  (`outputModelId`) — unless it is the aggregate's own CRUD query — so that every screen showing those
  rows asks for the same roles; one that does not is an error (`restricted-query-rows`), never ignored.
- Every generated class a request can open — pages, CRUD orchestrators, their view models and row
  records, listings, histories, use-case pages and their buttons — also names those roles
  (`@EyesOnly`). That is a second line only: Mateu does not refuse a page for its class annotation, so
  the check that protects the data is the one made before each read and each use case.
- **Workflow tasks.** A person's task with a role is offered only to that role (its candidate
  group), and the engine's forms app refuses to show, claim or complete it for anyone else; it learns
  who is signed in, and their roles, from the gateway, which takes them from the signed login cookie.
  A task with no role gets no form in the forms app, and the engine would offer it to every signed-in
  user; validate warns about it (`workflow-task-role`).
- **The catalogue** (IDP catalogue) only asks that you sign in: any signed-in user can browse it,
  whatever their roles.
- Without an identity provider in the model, one user per role to try it, whose name is the role's name in
  lower case (`salesmanager`) and whose password is set as described below. They are not for production.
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
