---
title: Identity & Security (IAM/IdP)
description: Who issues the identities the system trusts — and who may do what with which data
---

An enterprise information system needs three security answers, and modux models each one:

| Question | Element | Where |
|---|---|---|
| **Who are you?** (authentication) | **Identity Provider** | This page |
| **What may you do?** (RBAC) | [Roles](/manual/roles/) + `allowedRoles`/`allowedScopes` on use cases, or [permissions of your own](/manual/own-permissions/) | Behaviour |
| **On which data?** (ABAC) | **Access policies** on a bounded context | Below |

## Identity providers

An **IdP** is a first-class element: who issues the identities the rest of the model
trusts. Types: `CORPORATE` (employees), `B2C` (customers), `SOCIAL`, `PARTNER`. An IdP
is **ours** by default, or **federated** when an external system publishes it (a
partner's IdP, a social login) — drawn dashed, with a «publica» edge from its system.

Create it from the palette (**IdP (identidad)**, Estratégico group — key glyph, amber)
and wire the trust by drawing lines:

| Gesture | Meaning |
|---|---|
| **App → IdP** *(UI view)* | The app's users authenticate against this IdP («autentica con») |
| **Bounded context → IdP** *(context map)* | The context validates tokens issued by it («valida tokens de») |
| **ETL flow → IdP** *(context map)* | The pipeline runs as a **service identity** of this IdP — non-human subjects have identities too |
| **IdP → external system** *(context map)* | Federation: that system publishes the IdP |

Supr on any of those edges un-trusts (undoable); Supr on the IdP node deletes it and
clears every trust edge pointing at it. One system usually holds two or three IdPs —
the corporate one for the back-office apps and contexts, a B2C one for the customer
portal, a partner's for federated operations.

### In YAML

An IdP is one file under `modux/identityProviders/`, and an app (UI adapter) authenticates against it
with `identityProviderId`:

```yaml
# modux/identityProviders/idp-entradas.yaml
id: "idp-entradas"
name: "Entradas"
type: "B2C"                 # CORPORATE, B2C, SOCIAL or PARTNER
issuer: "http://localhost:8080/realms/entradas"   # a local issuer: Modux generates the Keycloak realm
projectId: "entradas"
```

```yaml
# modux/uiAdapters/ui-taquilla.yaml (excerpt)
id: "ui-taquilla"
name: "Taquilla"
identityProviderId: "idp-entradas"
appType: "APP"
```

With an issuer on `localhost`, generation writes a Keycloak realm (`keycloak/<project>-realm.json`)
with the model's roles, one user per role and the apps' clients; the users' passwords and the
confidential clients' secrets come from `.env`. With any other issuer, the IdP is yours: create the
clients and roles there.

## What an IdP generates

An app connected to an IdP with an **issuer** (`https://host/realms/<realm>` for Keycloak) gets
one login for the whole system, at the IdP:

- the shell (and any service opened directly) signs people in with **OIDC login** — a public
  client with PKCE, `shell` for the shell and one per app, named after its path;
- on success it issues the system's own signed cookie, `MODUX_AUTH` (the same one the
  [login without an IdP](/manual/roles/#one-login-without-an-identity-provider) uses), carrying
  the user and the **realm roles** (`realm_access.roles` of the access token) as `ROLE_*`
  authorities — what the use cases' `@PreAuthorize` and the menus check;
- every service accepts that cookie, and also the IdP's **JWT** on its machine border
  (`/mateu/**`, `/mcp`) for agents and `curl` — with the same realm roles;
- leaving (`/logout`) clears the cookie and ends the IdP session.

Nothing is discovered at startup, so a service boots whether or not the IdP answers yet. Two
variables adapt it to where it runs:

| Variable | What it says | Default |
|---|---|---|
| `MODUX_PUBLIC_URL` | Where people enter (the IdP sends them back to `/login/oauth2/code/modux` there) | `http://localhost:8088` for the shell; the Kubernetes manifests set the environment's host |
| `MODUX_IDP_BACKCHANNEL` | Where the service reaches the IdP when it knows it by another name (token, keys, user info) | the issuer |

### A Keycloak on your machine

When the issuer is on `localhost` (`http://localhost:8080/realms/entradas`), the IdP is part of
the local system: generation writes its realm, `keycloak/<realm>-realm.json`, with the model's
roles, **one user per role** (the role's name in lower case; its password is
`MODUX_USER_<ROLE>_PASSWORD`, generated at random into the output's `.env` and read by the import)
and the clients of the shell and the apps (public, PKCE, no password grant; the confidential
clients' secrets come from `.env` too). `mvn modux:deploy` (compose) and `up.sh` start Keycloak 26
with that realm imported — admin console at <http://localhost:8080> (`admin`/`admin`). Inside
compose the services reach it as `keycloak:8080` (`MODUX_IDP_BACKCHANNEL`) while the tokens keep
the browser's issuer.

### An IdP of your own

For an external IdP (a managed Keycloak, say), create in its realm the realm roles named like the
model's roles, and **public** clients with standard flow and PKCE (S256): `shell`, redirect URI
`https://<your-host>/*`, post-logout redirect `+`. No client secret travels in the deployment.

## Access policies (row-level authorization)

Beyond role checks, an **access policy** on a bounded context constrains **which rows** a
subject may see or act on — ABAC-lite, declared as a boolean expression over subject
and resource attributes:

```
subject.branchId == resource.branchId
```

On an aggregate (`appliesToId`) it is compiled into the predicate every read and write of
its rows goes through: listings, lookups, loads by id or natural key, saves and deletes. See
[Scopes & Row-Level Access](/manual/scopes/) for the expression language and the project's scope
(tenancy). Policies are edited in the bounded context's form (**Access policies** section).

## Roadmap

Declared, not yet modelled: **AI agents and scheduled triggers as service accounts**
(same pattern as ETL flows), a **scope catalog** with owners (today `allowedScopes`
are free strings), and **role ↔ IdP group provisioning** (mapping directory groups to
model roles). Lint rules for identity debt (an app with no IdP, a service subject
without identity) follow the same path.
