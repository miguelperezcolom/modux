import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("java")
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "io.mateu.modux"
version = "0.8.8"
// IDEA 262 splits JCEF into separate modules. Keep one editor and two disjoint IDE ranges.
// The fourth component distinguishes the Marketplace uploads, not the Maven release.
val modularJcef = providers.gradleProperty("modularJcef").orNull == "true"
if (modularJcef) version = "$version.1"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        // Build against a local IDE install when one is configured — it avoids downloading a
        // whole SDK, and it is what a developer already has. Falls back to a pinned Community
        // release so CI and a fresh clone work with no configuration.
        val local = providers.gradleProperty("moduxIdeaLocalPath").orNull
        if (!local.isNullOrBlank()) local(local) else intellijIdeaCommunity("2025.2")
        testFramework(TestFrameworkType.Platform)
        pluginVerifier()
    }
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    useJUnit()
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

intellijPlatform {
    // The plugin contributes no settings pages, so there is nothing to index — and the task
    // boots a headless IDE to find that out.
    buildSearchableOptions = false

    publishing {
        token = providers.environmentVariable("JETBRAINS_TOKEN")
    }

    pluginConfiguration {
        name = "Modux"
        ideaVersion {
            // 251 (2025.1) y no menos, MEDIDO con el Plugin Verifier: en 242 y 243 no existe
            // com.intellij.ui.jcef.utils.JBCefStreamResourceHandler, que es con lo que
            // EditorResources sirve el bundle del editor. Declarar 242 era prometer que el panel
            // abre en 2024.2, donde en realidad habría reventado nada más abrir un modelo.
            sinceBuild = if (modularJcef) "262" else "251"
            untilBuild = provider { if (modularJcef) null else "261.*" }
        }
        // Shown in the Marketplace listing and in the IDE's plugin updates dialog. HTML, and it
        // must be about THIS version — the full history belongs in the repository.
        changeNotes = """
            <h4>0.8.8</h4>
            <ul>
                <li>Fixed: what a git pull, another view or an agent had just written in the model could be lost when the diagram saved by itself.</li>
                <li>Those changes and yours are now merged, and it asks only about what both changed.</li>
                <li>After a Git conflict in the model, <code>mvn modux:merge</code> resolves what is not really one (needs version 0.8.8 of the Maven plugin).</li>
            </ul>
            <h4>0.8.7</h4>
            <ul>
                <li>Walk a workflow, a process or a use case step by step on the drawing.</li>
                <li>Export a view as a web page that is explored without modux.</li>
                <li>Planned and deprecated elements, and the day a contract is withdrawn.</li>
                <li>Evolve: review a change, apply it and verify it with <code>modux:evolve</code> (needs version 0.8.7 of the Maven plugin).</li>
            </ul>
            <h4>0.8.6</h4>
            <ul>
                <li>Search Everywhere (double Shift) finds the elements of the model by name.</li>
                <li>Go from an element to its generated classes, and from a class to its element.</li>
                <li>What <code>modux:validate</code> finds is listed in the Problems window.</li>
                <li>A new model is a single dialog, and comes ready to check and run.</li>
                <li>Copy and paste work in the text fields of the editor's panels.</li>
                <li>Domain stories, workshops as a timeline, and systems drawn from the outside in.</li>
            </ul>
            <h4>0.8.4</h4>
            <ul>
              <li>A use case can record who ran it by name (CURRENT_USER_NAME).</li>
              <li>With permissions of your own, everybody can be asked for a second factor (secondFactor).</li>
            </ul>
            <h4>0.8.3</h4>
            <ul>
              <li>With permissions of your own, a use case written by hand is allowed by scope when it says which aggregates it changes.</li>
              <li>Keycloak can log in to the mail server that sends the invitations.</li>
            </ul>
            <h4>0.8.2</h4>
            <ul>
              <li>With scopes, a unique key counts within each scope: two tenants can use the same value. Regenerate over your code to get the migration.</li>
              <li>A REST gateway can keep its Integration Hub reports across restarts.</li>
            </ul>
            <h4>0.8.1</h4>
            <ul>
              <li>Works in IntelliJ IDEA 2026.2, with its own download; the other one covers 2025.1 to 2026.1.</li>
              <li>New Model starts a project that runs, after showing the files it will write.</li>
              <li>New views: event modeling, workshops, functional analyses, requirements, high-level designs and a matrix of one type against another.</li>
              <li>Check lists what modux:validate finds, and adds the missing fields. Views made in the editor are no longer reported as errors.</li>
              <li>Open diagrams follow the changes on disk without losing yours.</li>
              <li>Generated rules are stricter: read the upgrade notes, then regenerate.</li>
            </ul>
            <h4>0.7.0</h4>
            <ul>
              <li>Generated applications are secure by default: signed-in callers, enforced role grants, signed messages, throttled sign-in. Several defaults are breaking: read the upgrade notes, then regenerate.</li>
              <li>The editor server binds to loopback and needs a session token; beyond loopback it needs MODUX_EDITOR_TOKEN.</li>
            </ul>
            <h4>0.6.8</h4>
            <ul>
              <li>Generated listings show an enum with the same label as its detail view.</li>
              <li>Generated systems get a .gitignore (build outputs, .env, IDE files; the custom modules stay versioned).</li>
              <li>import-asyncapi: what it imports belongs to a bounded context, under readable ids, with AsyncAPI's direction read right; payloads become models.</li>
              <li>The HLA document says what actually leaves each context, draws calls and projections, numbers its sections and adds a deployment section.</li>
            </ul>
            <h4>0.6.7</h4>
            <ul>
              <li>The editor no longer reloads the model when nothing changed on disk.</li>
              <li>ai-complete finds the hooks pending in English projects too; generated use-case pages and the hand-edit warning are in English.</li>
              <li>Notifications: renamed and wired to the events that send them.</li>
              <li>Generated systems: with an outbox, a use case whose custom steps save and publish runs in one transaction.</li>
              <li>import-openapi: an operation that declares a 2xx response is no longer typed by its default error.</li>
            </ul>
            <h4>0.6.6</h4>
            <ul>
              <li>A model in modux/ opens in the editor, as the Maven plugin finds it (modux/ wins over .modux/).</li>
              <li>The system map shows the strategic elements only: data models are no longer scattered over it.</li>
              <li>Generated systems: one Compose project per system (no more sharing containers and volumes), deploy prints the URLs the system exposes, Mateu 3.0-beta.68 (deep links into federated screens, one active menu section).</li>
              <li>The HLA document follows the project's language; import-openapi/asyncapi write into the project's model.</li>
            </ul>
            <h4>0.6.5</h4>
            <ul>
              <li>The editor speaks English by default, Spanish when the IDE does.</li>
              <li>The generated system follows the project's language (English unless defaultLocale says Spanish): the words the UI adds, messages, scripts, the system user.</li>
              <li>A form field naming another context's aggregate is a picker over the read model kept of it; money reads as money on a record's detail.</li>
              <li>Fixes: an operation taking a SEQUENCE number confirms (it hung PENDING); a Create{Agg} use case no longer clashes with the built-in one; no false "edited by hand" warnings.</li>
            </ul>
            <h4>0.6.4</h4>
            <ul>
              <li>The generated deployment is the same on every generation too (the definitions hash in the compose and deploy/targets.json): regenerating an unchanged model changes no file.</li>
            </ul>
            <h4>0.6.3</h4>
            <ul>
              <li>Workflow definitions come out the same on every generation: a redeploy no longer recreates EventConductor when the model has not changed.</li>
            </ul>
            <h4>0.6.2</h4>
            <ul>
              <li>What an event needs is no longer sent back to the caller: fields only the event carries (a confirmation link, a token) are handed over by the last custom step in a generated Outcome, and the caller gets the result only. An item overview opened from a search list shows as the overview, not as a form of its fields.</li>
            </ul>
            <h4>0.6.1</h4>
            <ul>
              <li>Fixes found by running a generated system end to end: workflow and email notifications listen on the topic their events are published to, the REST API accepts the identity provider's token, sequences and event-store columns are created by the migrations, projections carry list fields, and read models always expose their id.</li>
            </ul>
            <h4>0.6.0</h4>
            <ul>
              <li>Release aligned with modux-maven-plugin 0.6.0: workflows run on EventConductor (people's tasks with their forms, timeouts, exclusive splits), Mateu's page templates for query use cases (dashboard, to-do list, calendar, smart search, item overview), field stereotypes (rich text, HTML, Markdown), email and notifications.</li>
              <li>Aggregates: an enforced lifecycle (initial state, operations guarded by their transitions), editable drafts with operations, read-only fields, and values the system supplies (current user, now, correlative numbers without gaps). The event-sourced history records who did each thing.</li>
            </ul>
            <h4>0.5.0</h4>
            <ul>
              <li>Release aligned with modux-maven-plugin 0.5.0: calls to external systems, projections polled from an external operation or a legacy table, grouped queries for panels, and the identity provider as the system's login (a local Keycloak with its realm).</li>
              <li>A call to an external system is placed before the logic that reads its answer.</li>
            </ul>
            <h4>0.4.0</h4>
            <ul>
              <li>Release aligned with modux-maven-plugin 0.4.0: high-level patterns from one line (projections, calls between services, cached proxies), model checks before generating, one login without an identity provider.</li>
              <li>A view nobody has placed opens laid out by ELK.</li>
            </ul>
            <h4>0.3.0</h4>
            <ul>
              <li>Release aligned with modux-maven-plugin 0.3.0: deploy to local Docker or Kubernetes, with DNS.</li>
              <li>The model's environments carry their deploy target, registry, DNS provider and certificate issuer.</li>
            </ul>
            <p>Code generation is the <code>modux-maven-plugin</code>, a separate artifact.</p>
        """.trimIndent()
    }

    /**
     * `since-build` is a promise, and this is what checks it — the same Plugin Verifier the
     * Marketplace runs during moderation, so failing here is strictly better than failing there.
     * It already earned its keep: the original claim of 2024.2 was false, and the floor measured
     * out at 2025.1 (see `ideaVersion` above). What is listed here is the range actually
     * claimed — the floor, and the version built against.
     *
     * Run with `./gradlew verifyPlugin`. It downloads the IDEs it checks against, so it is not
     * part of the normal build.
     */
    pluginVerification {
        ides {
            // An installed IDE instead, without downloading any: -PmoduxVerifyIde=/path/to/the/IDE,
            // with -PmodularJcef=true when it is 2026.2 or later.
            val installed = providers.gradleProperty("moduxVerifyIde").orNull
            if (installed != null) {
                local(installed)
            } else {
                create(IntelliJPlatformType.IntellijIdeaCommunity, "2025.1")
                create(IntelliJPlatformType.IntellijIdeaCommunity, "2025.2")
            }
        }
    }
}

/**
 * Build the editor bundle from `editor/`, so the plugin packages the sources it was built with
 * and not whatever `dist/` happened to hold. That is not hypothetical: `editor/dist` is
 * gitignored, and the first Marketplace upload shipped a blank editor because the copy step below
 * copied a month-old build. Depending on the build makes the bundle a function of the sources.
 *
 * Incremental: gradle skips it unless the editor sources, its config, or its lockfile changed, so
 * the normal case pays a hash, not an `npm run build`. Needs node/npm on PATH and the editor's
 * dependencies installed (`npm ci` in `editor/`); the build fails loudly if either is missing.
 */
val buildEditor by tasks.registering(Exec::class) {
    val editorDir = rootProject.file("../editor")
    workingDir = editorDir
    val npm = if (System.getProperty("os.name").startsWith("Windows")) "npm.cmd" else "npm"
    commandLine(npm, "run", "build")

    inputs.dir(editorDir.resolve("src")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(
        editorDir.resolve("package.json"),
        editorDir.resolve("package-lock.json"),
        editorDir.resolve("tsconfig.json"),
        editorDir.resolve("vite.config.ts"),
        rootProject.file("../integration-hub/policy-contract.mjs"),
        rootProject.file("../integration-hub/policy-contract.d.mts"),
    )
    outputs.dir(editorDir.resolve("dist"))
}

/**
 * The editor bundle is built by `editor/` and copied in as a plugin resource. The plugin does
 * not vendor a second copy: one editor, two hosts.
 */
val editorBundle by tasks.registering(Copy::class) {
    dependsOn(buildEditor)
    from(rootProject.file("../editor/dist")) {
        include("*.js")
    }
    into(layout.buildDirectory.dir("editor-bundle/modux-editor"))
}

sourceSets.main {
    resources.srcDir(layout.buildDirectory.dir("editor-bundle"))
}

if (modularJcef) {
    val descriptor = layout.buildDirectory.file("modular-jcef/plugin.xml")
    val prepareModularDescriptor by tasks.registering {
        val source = layout.projectDirectory.file("src/main/resources/META-INF/plugin.xml")
        inputs.file(source)
        outputs.file(descriptor)
        doLast {
            val platform = "<depends>com.intellij.modules.platform</depends>"
            val xml = source.asFile.readText()
            check(platform in xml) { "Missing platform dependency in the base descriptor" }
            descriptor.get().asFile.writeText(xml.replace(platform, """
                <dependencies>
                    <plugin id="com.intellij.modules.platform"/>
                    <plugin id="com.intellij.modules.jcef"/>
                    <module name="intellij.libraries.jcef"/>
                    <module name="intellij.platform.ui.jcef"/>
                </dependencies>
            """.trimIndent()))
        }
    }
    tasks.named<org.jetbrains.intellij.platform.gradle.tasks.PatchPluginXmlTask>("patchPluginXml") {
        dependsOn(prepareModularDescriptor)
        inputFile.set(descriptor)
    }
}

tasks.processResources {
    dependsOn(editorBundle)
    // The POM of a new model asks for the Maven plugin of this same version.
    val pluginVersion = project.version.toString()
    inputs.property("pluginVersion", pluginVersion)
    filesMatching("modux-plugin-version.txt") { filter { it.replace("@version@", pluginVersion) } }
}

/**
 * `-PmoduxRunProject=/path/to/a/repo` opens that project straight away in the sandbox IDE,
 * instead of landing on the welcome screen. The point of the plugin is what happens when you
 * open a model, so getting there should not need clicking.
 *
 * `-PmoduxOpenFile=/path/to/a.modux-view.yaml` additionally opens that file, so a view document
 * (and the graphical editor it brings up) can be reached without navigating the tree.
 */
tasks.named<JavaExec>("runIde") {
    val project = providers.gradleProperty("moduxRunProject")
    val open = providers.gradleProperty("moduxOpenFile")
    argumentProviders.add(CommandLineArgumentProvider {
        listOfNotNull(project.orNull, open.orNull)
    })
    // The sandbox opens throwaway projects; skip the "trust this project?" gate so a passed file
    // opens straight away instead of waiting behind a dialog.
    jvmArgs("-Didea.trust.all.projects=true")
    jvmArgs("-Dide.browser.jcef.debug.port=9222")
}

/** Where the IDE this plugin is built against is: e2e/run.sh starts that same one. */
tasks.register("idePath") {
    val path = provider { intellijPlatform.platformPath.toString() }
    doLast { println("ide=" + path.get()) }
}
