---
title: Deploying
description: From the model to a running system — local Docker, a local cluster, or a managed one like Cloudfleet — with its DNS
---

One command deploys the generated system to an environment of the model:

```bash
mvn modux:generate
mvn modux:deploy -Dmodux.env=local   # the compose on your Docker
mvn modux:deploy -Dmodux.env=dev     # an environment of the model, on its Kubernetes context
```

In IntelliJ, **▶ Run** on an open view does the same: it saves, asks where — **Local** or an
environment of the model — and runs `modux:validate modux:generate modux:deploy` there, with the
output in the Run window. A remote environment is confirmed first. When it ends it offers the URLs to
open; the same menu stops the local system, keeping its data.

## Environments

They live in the project's deployment (`deployments/deployment-<project>.yaml`), one per
`DEV`, `STAGING` or `PROD`:

```yaml
id: deployment-tienda
dockerRegistry: docker.io/miguelperezcolom
environments:
  - environment: DEV
    deployTarget: KUBERNETES
    kubernetesContext: kind-lab            # a kind cluster: images are loaded, not pushed
  - environment: PROD
    deployTarget: KUBERNETES
    kubernetesContext: cloudfleet-hetzner  # any other context: images are pushed
    kubernetesNamespace: tienda            # default: <project>-<env>
    ingressDomain: ec1.mateu.io
    ingressClassName: nginx                # default
    ingressTlsEnabled: true                # default
    certIssuer: letsencrypt                # cert-manager ClusterIssuer
    dnsProvider: NETLIFY                   # NETLIFY, CLOUDFLARE, HETZNER or GODADDY
```

`local` always exists: it is the generated `docker-compose.yml` (Postgres, the
services, Kafka when the system uses messages, and the API gateway and shell when there is one). The deploy prints where to enter it:
`http://localhost:8088` when there is a shell (the API gateway is its front door); otherwise each
service on its own port, at the path of each app it serves (`http://localhost:8091/library`), or
at its root when it serves none. An environment with `deployTarget: DOCKER` deploys the same way.

### Kafka, only when it is used

Kafka is deployed, locally and in Kubernetes, when something needs it: a workflow, the capture of
changes, an Avro event, or code of a service that sends or reads messages. Your own code in
`{service}-custom` counts too: after adding the first `StreamBridge` or listener there, run
`mvn modux:generate` again and the broker is added.

### Reaching Postgres and Kafka from your machine

The compose publishes only what people enter by. Postgres and Kafka stay inside its network, so
they do not clash with whatever already uses 5432 or 29092. When something outside Docker needs them —
a service started from the IDE, a SQL client — add the second generated file, which publishes them
(and Mailpit's SMTP, 1025, when the system sends email):

```bash
docker compose -f docker-compose.yml -f docker-compose.host-ports.yml up -d postgres kafka   # kafka, if the system has it
```

The next `mvn modux:deploy` takes them off again. For a quick look at the database no port is needed:
`docker compose exec postgres psql -U user_app <service>`.

## The Compose project name

Docker Compose groups containers and volumes into a *project*, named after the folder unless the
file says otherwise. Every system generated with `outputPath: system` would then be the project
`system`: deploying one would recreate another's containers and reuse its volumes, its database
included. So the generated `docker-compose.yml` names its own project after the project id
(`name: library`), sanitized to Compose's rules (lowercase letters, digits, `-` and `_`, starting
with a letter or a digit). A plain `docker compose up` in the folder uses it too.

A system deployed **before** it had that name lives in the folder's project, with its data in
that project's volumes (`system_postgres_data`). Moving it silently would bring it up on empty
volumes, so `mvn modux:deploy` decides, once:

| What Docker holds | The project the deploy uses |
|---|---|
| Nothing under either name | the new one |
| Containers or volumes of the new one | the new one |
| Containers (running or stopped) of the folder's project, from **this** folder | the folder's — the system keeps its data |
| Containers of the folder's project from **another** folder | the new one: that stack is another system's |
| Only volumes of the folder's project, no container to say whose | none: the deploy stops and asks |

When it keeps the folder's name it says so in one line and pins it in the folder's `.env`
(`COMPOSE_PROJECT_NAME=system`; the rest of the file is left alone), which Compose reads
too: `docker compose ps`, `logs` or `down` in the folder address the same stack. To choose
explicitly — say, to answer the last case — pass `-Dmodux.composeProject=<name>`; choosing the new
name removes the pin. Do not commit that `.env` line: it describes this machine's Docker.

`up.sh` and `down.sh` do not use Compose: they run named containers (`<project>-postgres`,
`<project>-kafka`) with no volumes, and are not affected.

### Moving a stack to its new name

The data is in the folder project's volumes; copy it to the new project's, then drop the pin:

```bash
docker compose -p system down                     # stops it; volumes stay
docker compose -p library create postgres         # the new project's (empty) volume
docker run --rm -v system_postgres_data:/from -v library_postgres_data:/to \
  alpine sh -c 'cp -a /from/. /to/'
sed -i.bak '/COMPOSE_PROJECT_NAME/d' .env          # drop the pin (or edit .env by hand)
mvn modux:deploy -Dmodux.env=local                # finds the new project's volume: uses it
```

Check the system answers with its data before removing the old volumes
(`docker volume rm system_postgres_data`). Kafka holds no volume: its topics start empty either
way.

## What a Kubernetes deploy does

Every generated pod runs locked down: a non-root numeric user (10001, the one the generated
Dockerfiles declare; 70 for postgres, 1000 for kafka), no privilege escalation, all Linux
capabilities dropped, the `RuntimeDefault` seccomp profile, no service-account token, and a read-only
root filesystem with an `emptyDir` on `/tmp` (kafka keeps a writable root: its image writes its
configuration there). A default-deny `NetworkPolicy` lets in only the expected callers: the
gateway and the shell reach the services, the services reach each other, postgres and kafka; the
ingress controller reaches the runnables that declare hosts. Egress is not restricted. Images that
predate these Dockerfiles (named user `app`, no numeric uid) must be rebuilt.

Generation writes `deploy/k8s/<env>.yaml` and `deploy/targets.json`; the deploy:

1. Builds every generated project (`mvn install`; `-Dmodux.skipBuild` skips it).
2. Builds one image per runnable — each service, the API gateway, each shell — tagged with
   the moment of the deploy (`-Dmodux.tag` to choose it). On a `kind-*` context it loads them
   into the cluster; on any other it pushes them to `imageRegistry` (or the deployment's
   `dockerRegistry`), built for `linux/amd64` (`-Dmodux.platform`). Docker Hub and ghcr.io both
   work with your `docker login`.
3. Creates the namespace and, the first time, the `<project>-db` Secret with a random database
   password and the key that signs the system's login (`auth`, read as `MODUX_AUTH_SECRET` by
   every service, shell and the gateway) — never written to a file. A Secret created by an older
   version gets the missing `auth` key added.
4. Applies the manifest: Postgres (one database per service, on a volume) and, if the system uses
   messages, a single-node Kafka in the namespace; each runnable with its probes, waiting for the infrastructure before
   starting; an Ingress with TLS for the environment's hosts.
5. Waits for every rollout, then points the DNS of each host at the ingress.

## URLs and DNS

The hosts of an environment are:

- the shell's (entered through the API gateway): its `url` when it lives in `ingressDomain`,
  otherwise `<shell>.<ingressDomain>`;
- the `urls/` of each service that belong to the environment: those naming it
  (`environment: PROD`), and those naming none whose host lives in `ingressDomain`;
- without a shell, `<service>.<ingressDomain>` for a service with no URL of its own.

For each host the deploy reads the ingress' public address. A host that already resolves there
(a wildcard record, say) is left alone; otherwise the environment's `dnsProvider` gets an A
record (AAAA for IPv6, CNAME for a host name) in the zone that serves it, found by suffix. A host
that somebody else already points elsewhere is left as it is, with a warning: see
[modux is a guest in your DNS](#modux-is-a-guest-in-your-dns). The
credentials come from the environment, never from the model:

| `dnsProvider` | Variables |
|---|---|
| `NETLIFY` | `NETLIFY_AUTH_TOKEN` |
| `CLOUDFLARE` | `CLOUDFLARE_API_TOKEN` (Zone · DNS · Edit); records are not proxied |
| `HETZNER` | `HCLOUD_TOKEN` (the Cloud API, which now hosts Hetzner DNS) |
| `GODADDY` | `GODADDY_API_KEY`, `GODADDY_API_SECRET` |

### The records a domain needs

A domain needs more than its hosts: mail, SPF, a verification for a search engine. Those go in
`domains/`:

```yaml
# domains/acme.yaml
id: acme
name: acme.com
provider: NETLIFY          # none: modux prints the records for somebody to create by hand
records:
  - { type: MX, value: 10 mail.acme.com, purpose: mail }
  - { type: TXT, value: v=spf1 include:mail.acme.com -all }
  - { name: _dmarc, type: TXT, value: v=DMARC1; p=quarantine }
```

`name` is relative to the domain (`@` or none is the domain itself) and `type` is `A`, `AAAA`,
`CNAME`, `MX` or `TXT`. The hosts of the `urls/` are not listed here: the deploy points them.

After generating:

```bash
mvn modux:dns                                # only shows what is missing
mvn modux:dns -Dmodux.apply                  # adds it
mvn modux:dns -Dmodux.apply -Dmodux.prune    # and removes what modux added and is no longer in the model
```

### modux is a guest in your DNS

The zone is yours, and modux only adds to it:

- Every record modux creates gets a mark next to it, a TXT at `_modux.<domain>` that says which
  project it belongs to. **A record without that mark is never changed nor removed**, not even
  when its value is the one the model asks for.
- When the model wants something that contradicts a record of yours (another MX, another SPF, an
  address for a host that already has one), modux touches nothing in that domain and tells you.
- Taking a record out of the model does not delete it: that needs `-Dmodux.prune`, and only
  reaches the ones carrying this project's mark.

Hosts pointed by a version of modux older than this rule have no mark, so they count as yours. They
keep working; if their address changes, the deploy warns instead of moving them. Delete the old
record once and the next deploy creates it with its mark.

GoDaddy's API replaces all the records of a name and type at once. There, modux refuses to remove
one that shares its name and type with a record of yours.

An environment without `ingressDomain` publishes nothing: the deploy prints the
`kubectl port-forward` that reaches it.

## Copies of the data

An environment on Kubernetes keeps its databases on one volume. Say where their copies go, and the
deploy sets them up:

```yaml
  - environment: PROD
    deployTarget: KUBERNETES
    backup:
      bucket: acme-copies                              # S3-compatible, outside the cluster
      endpoint: https://fsn1.your-objectstorage.com    # none: AWS
      region: fsn1
      schedule: "0 3 * * *"        # default: every night at 3, UTC
      keepDays: 30                 # default
      checkSchedule: "0 5 * * 0"   # default: Sundays at 5, UTC
```

The keys of the bucket go in a Secret; without it the deploy stops and says how to create it:

```bash
kubectl -n <namespace> create secret generic <project>-backup \
  --from-literal=access-key=… --from-literal=secret-key=…
```

| Job | What it does |
|---|---|
| `backup` | Dumps each service's database, then copies the files of the content store installed with the system. The copy counts only once all of it is there. Then it removes the ones older than `keepDays` |
| `backup-check` | Restores the databases of the last copy in a Postgres of its own, without touching the system's. It fails if the copy does not restore, or if copies have stopped being made |

A failed job stays in the namespace; nobody is told unless your monitoring looks at failed jobs.

### Putting the data back

The deploy leaves a script per environment:

```bash
deploy/backup-prod.sh status      # the last jobs, and how they went
deploy/backup-prod.sh list        # the copies there are
deploy/backup-prod.sh now         # makes one
deploy/backup-prod.sh check       # restores the last one apart
deploy/backup-prod.sh restore 2026-12-23T030000Z
```

`restore` stops the services, restores everything apart and only then swaps it for what there was, so
if something fails the data is as it was. The previous databases stay as `<database>_before_<moment>`,
and the script says how to go back to them (`undo`). They take up disk: drop them when you no longer
need them. Files that are missing come back; the ones added since stay.

To recover on a new cluster, deploy there with the same `backup` and run `restore`.

### What it does not cover

- **What was written after the last copy is lost.** Copy more often (`0 * * * *`) to lose less; there is no
  going back to any given minute.
- **Kafka is not copied.** Events sent and not yet consumed are lost with the cluster. After a restore,
  services do not receive again the events they had already consumed.
- **Each database is copied on its own**, one after another: two services may be some seconds apart.
- **Files kept by a provider** (`PROVIDED`) are not copied: turn on versioning there.
- **The copies are not encrypted by modux**, and hold everything the databases do: keep the bucket private,
  with the provider's encryption on.

`modux:validate` warns when a production on Kubernetes has no `backup`, or its copies stay in the same cluster.

## Prerequisites

- **docker** (with `buildx` for pushed images) logged in to the registry.
- **kubectl** with the environment's context; **kind** for kind clusters.
- On the cluster, an ingress controller and, for TLS, cert-manager with the issuer you name.

## Identity: the model's IdP becomes the login

Declare an **IdP** element with its **issuer** and connect it to the apps: the shell signs people
in there (OIDC login, a public client with PKCE) and every service accepts the system's cookie or
the IdP's JWT — see [what an IdP generates](/manual/identity/#what-an-idp-generates).

- **Locally**, an issuer on `localhost` brings its Keycloak: the compose file (and `up.sh`) start
  it with the generated realm — the model's roles, one user per role, the clients.
- **On Kubernetes**, the manifests tell the shell where people enter (`MODUX_PUBLIC_URL`, from the
  environment's host). The IdP is yours: create the realm roles and the public clients (`shell`,
  redirect `https://<host>/*`). There are no client secrets to deploy.

## Troubleshooting

- **`No hay un entorno «…» en el modelo`** — the message lists the ones there are; run
  `mvn modux:generate` after adding one.
- **Pods `Pending`** — the cluster has no room: each runnable asks for 448 MiB.
- **Pod `Pending` with `disk-pressure`** — the pipeline worked; the NODE is out of
  disk. Kubernetes untaints it a few minutes after you free space past its eviction
  threshold (10% by default).
- **The generated `.java` files come out unformatted** — the JVM running Modux lacks
  the `--add-exports jdk.compiler/...` options google-java-format needs. Modux warns
  once with the exact list; `mvn spring-boot:run` already includes them, IDE run
  configurations usually don't.
