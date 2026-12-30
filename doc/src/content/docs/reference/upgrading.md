---
title: Upgrade notes
description: "What changes for the applications you generate, and for a Modux server you run, when you upgrade Modux."
---

Regenerate (`mvn modux:generate`) after upgrading the plugin: the notes below describe what the
regenerated code does differently and what you may need to do.

## 0.8.8

Change the plugin version to `0.8.8` and regenerate over the code you already have. It writes no migration, and no column
or stored value changes. **Update the IDE plugin too: it fixes a loss of data.**

- **The editor could erase what somebody else had just written.** It saves by itself a moment after each edit, whole files.
  If a `git pull`, another view or an agent wrote in the same file and the notice came late, that change was lost. Now it looks at
  the disk before saving and merges both, and it asks only about what both changed:
  [When the model changes while you draw](/manual/graphical-editor/#when-the-model-changes-while-you-draw).
- **`modux:merge`** finishes a Git merge or rebase that stopped in the model, by what the files say and not by their lines:
  [Working Together](/manual/working-together/).
- **`modux:read-code`** reads the compiled code of an old Java system and tells its modules, the tables each one writes and
  what ties them, to choose [which part leaves first](/manual/taking-over/#which-part-first). It changes nothing.
- **Spring Boot services** get a profile, `modux-strict-json`, off unless you turn it on: it refuses unknown properties and
  numbers sent as text. Turning it on may refuse calls of clients that work today.
- **The other languages** (Quarkus, Micronaut, ASP.NET Core, Axum, FastAPI, Fastify) are still experimental. Evolve runs
  them and checks their answers, and they can write in PostgreSQL within strict limits:
  [Portable Runtime Parity](/manual/portable-runtime-parity/).

## 0.8.7

Change the plugin version to `0.8.7` and regenerate over the code you already have. It writes no migration, and no column
or stored value changes. **Look at the first two before you deploy:**

- **Endpoints that did not exist answer now.** A use case that is the plain create, update or delete of an aggregate and
  says `exposedAsRest` was in the catalogue and the OpenAPI document, and answered 404. It asks for the same roles as the
  screens. With no `allowedRoles`, it is open to any signed-in caller, or to anyone in a system without login. If you do
  not want it, take `exposedAsRest` off. The same goes for one that a workflow or another service calls.
- **`modux:changes` finds more**, and may stop a build that passed: it compares the operations of the APIs you draw, each
  API version with itself, and names more consumers (projections, aggregations, email notifications, copies of another
  service's data). If your released catalogue was written by an earlier version, some fields show as added once.
- **An element can be planned or deprecated** ([`state`](/manual/element-state/)): what is planned is drawn and not
  generated; what is deprecated is generated, marked, and whoever uses it is told. A contract can say the day it goes
  (`sunsetDate`): its answers carry the `Sunset` header, and removing it that day breaks nobody.
- **A decision can be checked** ([`rules`](/reference/patterns/#decisions-that-are-checked)): who may not call or depend on whom. An accepted
  decision the model does not keep is an error of `modux:validate`. No decision is checked until you write its rules.
- **New documents**: `docs/architecture.md`, written when generating, draws the containers and each Kubernetes
  environment; `modux:arc42` writes the architecture document of the system, `modux:adr` the decisions, and `modux:af`
  adds an impact map. `docs/changes.md` starts with a picture of what changes and who it breaks.
- **`modux:evolve`** regenerates, refreshes the documents and runs the checks a change needs, by its risk:
  [the Evolve workflow](/getting-started/organic-driven-development/#refresh-linked-artifacts-and-verify).
- **`modux:import-database`** keeps the comments of the columns, and a column called like a word of Java gets an
  underscore (`class_`).
- **The editor** walks a workflow or a use case step by step, exports a view as a web page that needs no modux, and runs
  Evolve. It is in VS Code too: the extension is a file of the
  [release on GitHub](https://github.com/miguelperezcolom/modux/releases), not yet in the Marketplace.

## 0.8.6

Change the plugin version to `0.8.6` and regenerate over the code you already have. It writes no migration, and no
API, column or stored value changes. **Some screens and texts do:**

- **A row is chosen by its code and its name**: `T1 · Drill` where it said `T1`, in the pickers and in the listings
  that show a reference. Something with no name of its own shows what it refers to and its first date.
- **A reference is called as what it refers to**: `toolId` is «Tool», not «Tool id», unless the field has a `label`.
- **A refusal is said in words**: «Cannot lend: the tool is lent», not «Cannot lend in state LENT». The status code is
  the same; change whatever compares the text.
- **A yes/no field nobody filled in is not a yes** in a condition, and no longer fails there.
- **More is generated instead of left to write**: guards that ask what the operation receives (`input.<field>`), and
  values worked out when something is created (`dueOn: today + 7`). A guard that cannot be read is now an error of
  `modux:validate`; before, it appeared only when generating.
- **The editor** tells domain stories, runs workshops as a timeline and draws a system from the outside in.
- **The IntelliJ plugin** finds the elements of the model by name (double Shift), goes from an element to its classes
  and back, lists what `modux:validate` finds in the Problems window, and creates a model with a single dialog.

## 0.8.5

Change the plugin version to `0.8.5` and regenerate over the code you already have. It writes no migration.
The first two are for projects with [permissions of their own](/manual/own-permissions/).

- **A field only some may see.** `permissions.fieldPermissions` on an aggregate: whoever reads the row without that
  permission does not get the value, on the screens or the REST API. Nothing changes until you ask for it.
- **The generated `docker-compose.yml` can be read again.** With the catalogue or the workflow forms, the gateway's
  variables ended up in the wrong place and Compose refused the file. The gateway of a system without a shell also
  gets its `Dockerfile`, which that file asked for.
- **The editor** traces requirements, analyses and designs through their life cycle, says what is missing in large
  matrices, and stays quick with large catalogues.

## 0.8.4

Change the plugin version to `0.8.4` and regenerate over the code you already have. It writes no migration.
Nothing changes until you ask for it. Both additions are for projects with [permissions of their own](/manual/own-permissions/).

- **Who did it, by name.** `systemValue: CURRENT_USER_NAME` gives a field the person's name. Keep `CURRENT_USER`, the
  provider's id, next to it: the rules compare that one. The new field does write a migration, with nothing in
  the rows you already had.
- **A second factor for everybody.** `authorization.secondFactor: true`, in the project that has the Access service.
  Keycloak imports the realm only once: one that is already running is changed by hand, as the guide says.
- **The sign-in page follows the browser's language.** In a new realm, `MODUX_ACCOUNTS_LOCALE` chooses the language of
  the invitations.

## 0.8.3

Change the plugin version to `0.8.3` and regenerate over the code you already have. It writes no migration.
Both changes are for projects with [permissions of their own](/manual/own-permissions/).

- **A use case written by hand is allowed by scope.** With only `Custom` steps, it asked for its permission in
  every scope (`*`). When its steps say which aggregates they change (`changesAggregateIds`) and read
  (`readsIds`), and all of them have a scope, a grant in one scope is now enough. Before you deploy, check that
  any SQL of your own in those steps filters by scope. A step that declares nothing asks for `*`, as before.
- **Keycloak can log in to the mail server.** Set `MODUX_SMTP_AUTH`, `MODUX_SMTP_USER`, `MODUX_SMTP_PASSWORD` and
  `MODUX_SMTP_STARTTLS` before the realm is first imported. In a realm that already exists, change it in the
  Keycloak console.

## 0.8.2

Back up your databases, change the plugin version to `0.8.2` and regenerate **over the code you already have**,
so that Modux writes the next migration.

- **With scopes, a unique key counts within each scope.** It used to count for the whole table: two tenants could not
  use the same bank reference, and the refusal told one that the other had it. The finder of the key also returned
  another tenant's row. The next generation writes a migration that creates each new index and drops the old one.
  If a value has to be unique among all the tenants, put its aggregate in `globalAggregateIds`. See
  [Unique keys](/manual/aggregates/#unique-keys).
- **A REST gateway can keep its Integration Hub reports across restarts.** It is optional, and needs a private volume
  for each gateway and replica. See
  [the gateway guide](https://github.com/miguelperezcolom/modux/blob/v0.8.2/integration-hub/gateway.md#keep-reports-across-restarts).

## 0.8.1

Back up your databases, change the plugin version to `0.8.1`, regenerate and review the diff before you
redeploy. The first group can stop a generation, a build or a start that worked before.

### May need a change from you

- **A condition Modux cannot translate stops the generation.** A guard or an invariant it did not understand
  used to be left out of the code, so the rule was not enforced. Rewrite it as a comparison, or move it to a custom step.
- **An input with `systemValue` is no longer taken from the caller.** The service fills it (the signed-in
  person, for example), and whatever a request sends for it is ignored. Before, a caller could say they were someone else.
- **Required fields are enforced when an aggregate changes**, null and blank included. Check callers and stored
  rows that leave one empty.
- **An event history must start at one and have no gaps.** Imported histories that start at zero, or miss
  events, are refused when they are read. Review them before you deploy.
- **A human task with a deadline expires.** A task assigned to a role with only a deadline used to stay open.
  Remove the deadline if it should.
- **An agent in a workflow needs a bounded answer.** Decisions without a limit, model types the contract does
  not support and agent steps that run several times are refused by the check.
- **The generated assistant is called `modux-assistant` in Baton**, not `assistant`, so that it never replaces one
  of yours. Update what refers to it by name.
- **A cron expression of five fields is a validation error.** Spring needs six, and the service did not start.
- **A projection fed from outside refuses an incomplete answer** (rows without an id, repeated ids, a partial
  page) and keeps the last complete copy.

### What else changes


- **The menu goes where the app says.** `appVariant` of an app (`MENU_ON_LEFT`, `MENU_ON_TOP`, `TABS`,
  `HAMBURGUER_MENU`) was accepted and ignored; now it is used. If a model of yours has one, its menu moves.
  With `MENU_ON_LEFT`, Mateu 3.3.3 does not show the greeting with *Log out*: use `HAMBURGUER_MENU` if people sign in.
- **A project can manage its own permissions** (`authorization.mode: LOCAL_PERMISSIONS`, see
  [Permissions of Your Own](/manual/own-permissions/)). It is an option: a project that does not ask for it
  keeps the roles of its identity provider.
- **Kafka is deployed only when the system uses messages** (a workflow, the capture of changes, an Avro
  event, or code that sends or reads messages, yours included). If yours does not, the broker an earlier
  version started is left running, with nothing connected: locally, remove it with
  `docker compose up -d --remove-orphans` in the generated folder; in Kubernetes, with
  `kubectl delete statefulset,service,networkpolicy kafka -n <namespace>`.
- **A listing is narrowed by its enumerations.** `{Aggregate}CrudAdapter.search` takes the new
  `{Aggregate}Filters` instead of `NoFilters` when the aggregate has a field with a closed list of values.
  Code of yours that calls it has to pass one.
- **An optional text left empty passes its validations**, and in a unique key it is stored as no value
  (null), so two empty ones do not clash. Rows already stored with an empty text stay as they are until
  they are next saved.
- **A use case's screen answers once.** It shows what the use case returned, and says «done» only when it
  returns nothing; it used to do both. Tests of yours that wait for «done» on a use case with a result
  have to wait for the result. The generated end-to-end suite waits for the right text, also in English.
- **The generated tests of an aggregate try its rules**, one by one. The empty tests that were generated for
  invariants and operations, which always passed, are gone.
- **An aggregate that is editable only in some states refuses the change when its state is empty**, with the
  same message as in any other state. It failed with an internal error.

## 0.7.0 — stricter security defaults

These changes are **breaking** for some setups. They make the generated defaults safe to deploy, and
they fix security issues of 0.6.8 and earlier (see the
[advisories](https://github.com/miguelperezcolom/modux/security/advisories)): upgrade and regenerate.

### How to upgrade

1. **Back up** the databases of every environment you will redeploy, and keep the current images, so
   you can go back.
2. **Change the plugin version** in your project's `pom.xml` (`io.mateu.modux:modux-maven-plugin`,
   `<version>0.7.0</version>`). If you installed Modux from source, check out the tag first:
   `git checkout v0.7.0`, then `./install.sh`.
3. **Regenerate**: `mvn modux:generate`. It writes the new random secrets into `.env` (git-ignored)
   and adds only the ones missing, so existing values are kept. Review the diff of the generated zone.
4. **Drain the topics** if the system has roles or an identity provider and uses the bus (see
   *Signed messages* below): stop what publishes (the gateway and the services' entry points), wait
   until every consumer group has caught up, then redeploy everything. To check that a group has
   caught up, its `LAG` column must be 0 for every partition:

   ```sh
   docker compose exec kafka kafka-consumer-groups \
     --bootstrap-server localhost:9092 --describe --all-groups
   ```

   (On Kubernetes, run the same command with `kubectl exec` in the broker's pod.)
5. **Redeploy every service, shell, gateway and the IDP catalogue together**, with the same
   `MODUX_AUTH_SECRET` everywhere (`mvn modux:deploy`, or `docker compose up -d --build`). Expect the
   consumers to take a little while to rejoin their groups after the restart (under a minute is
   normal); events published meanwhile wait in the topics and are processed afterwards.
6. **Sign in** with the new passwords: `.env` for compose and `up.sh`; on Kubernetes, the
   namespace's Secret (see *Scaffold users* below).

### Generated applications

- **Use-case REST endpoints need a signed-in caller.** `/v1/...` (and SOAP `/ws/...`) now answer
  only authenticated callers — the system's login cookie, the identity provider's JWT, or HTTP
  Basic — when the model declares roles or an identity provider. Anonymous calls get `401`.
  Mark a use case `publicAccess: true` in the model if it really must be callable without signing
  in. A model with no roles and no identity provider is unchanged (it declares no authorization),
  but the linter now warns about it (`no-authorization-declared`) and its services log at startup
  that every endpoint is public.
- **Requests a browser sends for another site are refused.** Services, shells and the gateway
  answer `403` to a state-changing request (anything but GET, HEAD, OPTIONS, TRACE) whose
  `Sec-Fetch-Site` says another site, or whose `Origin` is another host. Clients that send neither
  header (services, the workflow engine, scripts, webhooks) are not affected. If pages of another
  origin must call the API from a browser, list those origins in `MODUX_TRUSTED_ORIGINS`
  (comma-separated, e.g. `https://ops.example.com`).
- **A role's `allowedUseCaseIds` is enforced.** A use case that a role grants through its
  `allowedUseCaseIds` (and that lists no `allowedRoles` of its own) can now be run only by the roles
  that grant it, plus the system identity. Before, it was open to any signed-in caller. Check that
  every role that should run such a use case lists it.
- **The IDP catalogue** (the generated `idp-catalog` app: services, APIs, events, roles and findings,
  at `/_idp-catalog` through the gateway, port 8099 on its own) **requires the system's login** when
  the system declares roles or an identity provider: it takes the login cookie the shell or any service leaves, and sends whoever has none to
  `/login` (`MODUX_LOGIN_URL` changes it): the shell's login, through the gateway. In a system
  without a shell, the compose file points it at the first service's login
  (`http://localhost:<port>/login`); sign in there and come back, since the login cookie belongs to
  the host whatever the port. It needs `MODUX_AUTH_SECRET`, like the services.
- **gRPC follows the same rules.** With roles or an identity provider, every rpc needs a signed-in
  caller — `authorization: Bearer <JWT>` or `Basic …` metadata, the system's login cookie, or a
  sibling service's identity — except the rpcs of `publicAccess` use cases. Others get
  `UNAUTHENTICATED`; a caller without the use case's role gets `PERMISSION_DENIED`.
- **`MODUX_AUTH_SECRET` is required.** Every service, shell and the API gateway refuses to start
  without it (at least 32 characters, the same everywhere), except under the `local` profile on a
  developer machine (never in Kubernetes). Generation writes a random one into the output's `.env`
  (git-ignored), which `docker compose` and `up.sh` read. `mvn modux:deploy` adds it to the
  namespace's Secret if an older version created that Secret without it. For manifests you apply
  yourself (`<service>/k8s/*.yaml`), create it once:
  `kubectl create secret generic modux-auth --from-literal=secret="$(openssl rand -hex 32)"`.
  Changing the secret signs everyone out.
- **Scaffold users have no known password.** With roles and no identity provider, each role's
  user takes its password from `MODUX_USER_<ROLE>_PASSWORD` (at least 12 characters, not the user
  name). `.env` holds generated ones for compose and `up.sh`; under the `local` profile a missing
  one is generated for that run and printed once in the log; anywhere else that user is not
  created. On Kubernetes, `mvn modux:deploy` makes up each password once in the deployment's Secret
  (`<project>-db`, key `modux-user-<role>-password`) and the manifests pass it on: read it with
  `kubectl -n <namespace> get secret <project>-db -o jsonpath='{.data.modux-user-<role>-password}' | base64 -d`.
  After 5 failed sign-ins of a user from one client address, that user is refused
  (`429`) from that address for 15 minutes; after 50 failures from one address, every sign-in
  from it is. HTTP Basic, the login form and gRPC's Basic metadata are all counted. The client
  address is the one the gateway signs (`X-Modux-Client`), never a client's own `X-Forwarded-For`.
  Behind an ingress controller, the gateway takes the address the controller wrote:
  `MODUX_TRUSTED_PROXY_HOPS` sets how many trusted proxies stand in front of it (the generated
  Kubernetes manifests set 1 for a gateway with public hosts; compose runs with 0).
- **Generated Keycloak realms** (an identity provider on `localhost`) take the users' passwords and
  the confidential clients' secrets from `.env` as well, and public clients no longer allow the
  password grant. If you integrate Baton with the generated realm, configure its clients with the
  `BATON_*_CLIENT_SECRET` values from `.env`.
- **Compose needs its `.env`.** `docker compose up` stops with a message naming the missing
  variable if `.env` lacks one: run `mvn modux:generate` again (it only adds what is missing,
  never changes a value) or set it yourself. The workflow engine's system password
  (`MODUX_SYSTEM_PASSWORD`) and console password (`EC_ADMIN_PASSWORD`) no longer have defaults.
- **Calls between services carry the caller's identity, not their credentials.** A use case
  calling another service's use case passes on the identity provider's bearer token, or a
  short-lived identity assertion signed with `MODUX_AUTH_SECRET`; calls to external systems carry
  nothing of the caller's. Configure an external system's own credentials explicitly.
- **The gateway's proxy cache only serves anonymous requests.** Requests with credentials always
  reach the service (`X-Cache: BYPASS`).
- **Generated e2e suites** read the scaffold passwords from the environment: run them with the
  system's `.env` loaded (`set -a; . ../.env; set +a`).
- **Signed messages between services** (systems with roles or an identity provider). Every
  message a generated service publishes is signed with `MODUX_AUTH_SECRET`, and consumers refuse
  unsigned or invalid ones (logged, never run). Regenerate and redeploy **all** services of a
  system together, with the same `MODUX_AUTH_SECRET` everywhere, and drain the topics first:
  messages queued by older versions are refused. Subscriptions to events from outside the project
  (a `sourceService` that is not one of its services) still accept unsigned events, with a warning.
  Async use-case commands run as the user who sent them, and are bean-validated. Projections and
  email notifications check the signature too. A signature holds only on the topic it was signed
  for and for `MODUX_BUS_MAX_AGE` (7 days by default): to reprocess older dead letters, raise it for
  that run. A refused message is not retried; where the consumer has a dead-letter topic it goes
  there at once, ready to be reprocessed. Subscriptions with idempotency now skip repeated deliveries by message id. See
  [Domain events](/manual/domain-events/#who-may-put-a-message-on-the-bus) for what remains
  possible within the window.
- **Outbox.** A service with the transactional outbox gets a migration that adds the `sent_by`
  column: the relay sends each event as the caller it was stored for, so the signature names them.
- **Kafka.** Topic auto-creation is off unless `MODUX_KAFKA_AUTO_CREATE_TOPICS=true` (the generated
  compose, `up.sh` and the single-node Kubernetes broker set it); create the topics of a production
  broker in advance. For a secured broker set `KAFKA_SECURITY_PROTOCOL` (e.g. `SASL_SSL`),
  `KAFKA_SASL_MECHANISM` and `KAFKA_SASL_JAAS_CONFIG`.
- **Local infrastructure listens on 127.0.0.1.** Postgres, Kafka, Keycloak, the workflow engine,
  Mailpit and the schema registry of the compose file and `up.sh` are published on loopback only.
- **Workflow engine.** Requests authenticated as the system user are logged by
  `<package>.audit.SystemCaller`. Outside the `local` environment, `mvn modux:deploy` warns when
  the engine would use Baton's development client secret: set `BATON_WORKFLOW_CLIENT_SECRET`.
- **Kubernetes manifests are locked down.** Pods run as numeric non-root user 10001 with a
  read-only root filesystem (only `/tmp` is writable), no service-account token, no capabilities
  and the RuntimeDefault seccomp profile: rebuild the images from the regenerated Dockerfiles
  (older images with a named user fail `runAsNonRoot`), and move custom code that writes outside
  `/tmp`. A default-deny NetworkPolicy admits only the gateway, the shell, sibling services and,
  for pods with public hosts, the ingress controller (it needs a CNI that enforces policies).
  Per-service manifests tag images with the project version instead of `latest`.
- **The API gateway runs on Spring Boot 4 / Spring Cloud 2025.1**, like the services: custom
  gateway code must compile on Spring Framework 7.
- **Model text is escaped for where it lands** (Java, XML, JSON, Markdown, shell). Names nested in
  elements, field references and configuration values that could not be written safely are now
  refused at generation, with the element named.
- **Cron expressions, time zones and external table names are validated.** A scheduled trigger's
  `cronExpression` must be a cron expression (or a macro such as `@daily`), its `timezone` a zone id,
  and an external system's table name an identifier; otherwise the model is not generated
  (`unsafe-name`).
- **Model names must be identifiers.** Element names and ids containing `/`, `\`, `..` or control
  characters are a lint error (`unsafe-name`) and the model is not generated.

### A Modux server you run

- **Beyond loopback, the editor API needs a configured token.** A server bound to a non-loopback
  address, or whose allowed hosts are not loopback only, refuses to start without
  `MODUX_EDITOR_TOKEN` (24+ characters) and no longer hands the token out at `/modux/editor/session`.
  Give the token to the page hosting the editor.
- **Helm chart:** see below.
- **Container image:** the application files are no longer writable by the runtime user; the
  working directory is `/data`. The `modux` user is uid 1001 in group 1001.

### The Helm chart

- `editor.allowedHosts` has no default and must be set (`--set editor.allowedHosts=modux.example.com`).
- The editor token and the database password are generated into Secrets on install and kept
  across upgrades. The pod runs as uid/gid 1001 (the image's user and group) with a read-only root
  filesystem.
- **An existing release keeps its database password**, because the database was initialised with
  it. If it is still the chart's old default (`modux`), the upgrade says so; rotate it:

  ```sh
  NEW=$(openssl rand -hex 20)
  kubectl -n <namespace> exec <release>-postgresql-0 -- env PGPASSWORD=modux \
    psql -h 127.0.0.1 -U modux -d modux -c "ALTER USER modux PASSWORD '$NEW'"
  kubectl -n <namespace> patch secret <fullname>-db --type=merge \
    -p "{\"stringData\":{\"MODUX_DB_PASSWORD\":\"$NEW\",\"password\":\"$NEW\"}}"
  kubectl -n <namespace> rollout restart deployment/<fullname>
  ```

  The `modux` user changes its own password, so no admin password is needed. `<fullname>` is the
  release's full name (`kubectl get secret,deploy` lists it). A fresh install always gets a random
  password.
