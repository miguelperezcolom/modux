---
title: Installation
description: What you need to work with Modux — the Maven plugin, optionally the IntelliJ plugin, and the optional modux server that hosts the web editor
---

There is nothing to install to *run* Modux: the model is a directory of YAML files in your
repository, and the [Maven plugin](/reference/maven-plugin/) reads it and generates the code.
Everything else is optional tooling around those files.

| Piece | What it does | Needed? |
|---|---|---|
| **`modux-maven-plugin`** | Validates the model, generates the system, deploys it, imports contracts | **Yes** |
| **IntelliJ plugin** | The graphical editor, over the repository's model files | Optional |
| **An AI agent** + the `modux-model` skill | Authors the model by editing its files | Optional |
| **The modux server** | Hosts the web build of the graphical editor and its REST API | Optional |

## Requirements

- **Java 21** or later and **Maven 3.9+**
- **Docker**, to run the generated system locally (`mvn modux:deploy`)
- `kubectl` (and `kind` for a local cluster), only to deploy to Kubernetes

## The Maven plugin

**Install it from the sources first.** The plugin is not on Maven Central yet, so Maven cannot
download it: build it into your local Maven repository (`~/.m2`) once, from the tag of the
version you want:

```bash
git clone https://github.com/miguelperezcolom/modux.git
cd modux
git checkout v0.8.7          # or stay on main for the latest
mvn -f model-driven-generator/pom.xml install -DskipTests
mvn -f plugin/pom.xml install
```

Then declare it in the `pom.xml` of the project that holds the model — see the
[Quick Start](/getting-started/quick-start/#1-a-maven-project-with-the-plugin):

```xml
<plugin>
  <groupId>io.mateu.modux</groupId>
  <artifactId>modux-maven-plugin</artifactId>
  <version>0.8.7</version>
</plugin>
```

The version must be one you installed (`ls ~/.m2/repository/io/mateu/modux/modux-maven-plugin`).
Once releases reach Maven Central, Maven will resolve it like any other plugin and this step
goes away. A CI runner needs the same: see [CI/CD](/getting-started/cicd/).

## The IntelliJ plugin

The plugin (`Modux`) hosts the [graphical editor](/manual/graphical-editor-guide/) inside
IntelliJ IDEA 2025.1 or later, over the model files of the open repository. Install it from
the zip attached to each [GitHub release](https://github.com/miguelperezcolom/modux/releases)
using *Settings → Plugins → ⚙ → Install Plugin from Disk…*.

Choose the ZIP matching **Help → About**. Builds 251 through 261 use the three-component
version. Build 262 and newer use the ZIP with an extra `.1` after the release number. Both
use the same three-component Maven plugin version. The latter package declares the split
JCEF modules. Use an IDE with JCEF enabled and its bundled JetBrains Runtime. If the runtime
cannot start the browser, you can still edit the view as YAML.
Take the release that matches your Maven plugin.

:::caution
The JetBrains Marketplace still serves an old version of the plugin (0.1.x): it opens
`index.yaml`, has no *New → Modux View* and does not match these docs. Use the release zip until
the Marketplace is updated.
:::

To build it yourself:
`cd intellij-plugin && ./gradlew buildPlugin` for the classic descriptor, or
`cd intellij-plugin && ./gradlew -PmodularJcef=true buildPlugin` for 262 and newer.
Both ZIPs land in `build/distributions/`. Compile both against the pinned SDK.

Then *New → Modux Model* initialises the model directory of a repository (`.modux/`) and
*New → Modux View* creates a view document (`*.modux-view.yaml`); opening a view document
opens the editor. The plugin only edits files: generation is still `mvn modux:generate`,
which reads `.modux/` as well as `modux/`.

## Authoring with an AI agent

An agent edits the model the way it edits code — reading and writing the files. The modux
repository ships a skill for it, `.claude/skills/modux-model/SKILL.md`: the metamodel in
brief, the referential rules the JSON schema cannot express, and the validate → generate
loop. Copy it into your repository's `.claude/skills/` (or point any other agent at it).
See [Editing the Model](/getting-started/yaml-editing/#authoring-with-an-ai-agent).

## The modux server (optional)

The server is a Spring Boot application that serves the web build of the editor and the
REST API it talks to. It has no UI of its own: the bundle `/modux-editor/modux-editor.js`
defines `<modux-editor-connected base="/modux/editor">`, which you embed in a page served
from the same origin. Most people do not need it — the IntelliJ plugin does not use it.

```bash
git clone https://github.com/miguelperezcolom/modux.git
cd modux
./install.sh            # builds the jar and drops a `modux` launcher in ~/.local/bin
modux                   # → http://localhost:8192
```

`MODUX_PORT` and `MODUX_HOME` vary the port and the home directory (`~/.modux`, where the
server remembers which model it opened last, and reopens it). The first time, point it at a
model with `--modux.model-file=<path>` — a directory is read as one file per element, a file
as the older single-file store.
`./install.sh --docker` builds the runtime image instead and the launcher runs the container
with `~/.modux` mounted as home. From the sources: `cd model-driven-generator && mvn
spring-boot:run` (same port).

### Against a database

The server can also keep the model in PostgreSQL (or H2) instead of on disk — the
`DATABASE` store backend, interchangeable with files behind the same port (see
`docs/design/storage-ports.md` in the repository). The Docker image seeds that on its first
boot:

```bash
mvn -f model-driven-generator/pom.xml package -DskipTests
docker build -t modux:dev .

# the container listens on every interface, so the editor API needs a token of your own
export MODUX_EDITOR_TOKEN=$(openssl rand -hex 32)

# against the filesystem:
docker run -p 127.0.0.1:8192:8192 -e MODUX_EDITOR_TOKEN -v ~/.modux:/data/modux-home modux:dev

# against a database:
docker run -p 127.0.0.1:8192:8192 -e MODUX_EDITOR_TOKEN \
  -e MODUX_BOOTSTRAP_DB='jdbc:postgresql://host:5432/modux' \
  -e MODUX_DB_USER=modux -e MODUX_DB_PASSWORD=… modux:dev
```

Bound beyond loopback, the server refuses to start without `MODUX_EDITOR_TOKEN` (at least 24
characters) and does not hand the token out at `/modux/editor/session`: the page hosting the
editor gets it from its `token` attribute, a `#token=…` fragment in its URL, or the person typing
it when asked. The `modux --docker` launcher generates one per start and prints it.

A Helm chart for modux plus PostgreSQL lives at
[`deploy/chart/modux`](https://github.com/miguelperezcolom/modux/tree/main/deploy/chart/modux):

```bash
cd deploy/chart/modux
helm dependency update
helm install modux . --namespace modux --create-namespace \
  --set editor.allowedHosts=modux.example.com
```

`editor.allowedHosts` has no default: name the host(s) the editor is reached by (`*` accepts any
`Host` header; the token still guards the API). The editor API token is generated into the Secret
`<release>-editor` on install and kept across upgrades (or give your own with `editor.token` /
`editor.existingSecret`):

```bash
kubectl -n modux get secret modux-editor -o jsonpath='{.data.token}' | base64 -d
```

For an external database: `--set postgresql.enabled=false
--set externalDatabase.jdbcUrl=jdbc:postgresql://…`. The image must be visible to the
cluster (push it to your registry and `--set image.repository=…`; on a local k3s,
`docker save modux:dev | sudo k3s ctr images import -` also works). The database password is
generated into the Secret `<release>-db` on install (or set `postgresql.auth.password`); an
existing installation keeps the password it already has — rotate it if it is still the old
`modux` default. The pod runs as a non-root user with a read-only root filesystem.

## The modux repository

```
modux/
├── model-driven-generator/   # The generator (and the optional server that hosts the web editor)
├── plugin/                   # modux-maven-plugin
├── editor/                   # The graphical editor (Lit web component)
├── intellij-plugin/          # The IntelliJ plugin hosting the editor
├── deploy/chart/modux/       # Helm chart for the server (+ Bitnami PostgreSQL)
├── sample/                   # Example models
├── media/                    # Example systems behind the videos
└── doc/                      # This documentation site
```

## Next steps

Follow the [Quick Start](/getting-started/quick-start/) to generate your first app.
