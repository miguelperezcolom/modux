package io.mateu.modux.idea;

import com.google.gson.JsonObject;
import com.intellij.DynamicBundle;
import com.intellij.execution.ExecutionException;
import com.intellij.execution.RunContentExecutor;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.filters.UrlFilter;
import com.intellij.execution.process.ColoredProcessHandler;
import com.intellij.execution.process.OSProcessHandler;
import com.intellij.execution.process.ProcessEvent;
import com.intellij.execution.process.ProcessListener;
import com.intellij.execution.process.ProcessHandler;
import com.intellij.execution.process.ProcessTerminatedListener;
import com.intellij.ide.BrowserUtil;
import com.intellij.ide.util.PropertiesComponent;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.ui.popup.PopupStep;
import com.intellij.openapi.ui.popup.util.BaseListPopupStep;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * ▶ on a view: deploy and run the project, on this machine or in an environment of the model.
 *
 * <p>The work is the Maven plugin's ({@code modux:validate modux:generate modux:deploy}); this only
 * asks where, shows the output in the Run window and offers the URLs the deploy prints. The question
 * is asked every time, with the project's last answer preselected, so the target is never implied —
 * the same as the EventConductor plugin does. A remote one is confirmed too.
 */
final class ModuxRunner {

    static final String LOCAL = "local";
    private static final String LAST_TARGET = "modux.run.target";
    static final Key<ProcessHandler> RUNNING = Key.create("modux.run.process");
    /** The deploy ends listing where to enter: {@code [INFO] Modux:   http://localhost:8091/hola}. */
    private static final Pattern URL_LINE = Pattern.compile("Modux:\\s+(https?://\\S+)\\s*$");

    private ModuxRunner() {}

    /** Somewhere to deploy; {@code context} is null when it is this machine's Docker. */
    record Target(String name, @Nullable String context, @Nullable String namespace) {
        boolean remote() {
            return context != null;
        }

        String label() {
            if (LOCAL.equals(name)) return tr("Local (Docker on this machine)", "Local (Docker de esta máquina)");
            return name + " — " + where();
        }

        String where() {
            if (!remote()) return tr("Docker on this machine", "Docker de esta máquina");
            return "Kubernetes " + context + (namespace == null ? "" : " / " + namespace);
        }
    }

    /**
     * Check it can run and ask where. Called off the EDT, from the webview: what is thrown here is
     * shown in the editor's banner.
     */
    static void start(Project project, @Nullable VirtualFile catalog, JsonObject request) {
        var dir = projectDir(catalog);
        var targets = targets(request);
        var output = dir.resolve(request.has("outputPath") ? request.get("outputPath").getAsString() : "generated");
        ApplicationManager.getApplication().invokeLater(() -> choose(project, dir, output, targets), project.getDisposed());
    }

    /**
     * What changed since the last release, or the release of a version; {@code done} gets what
     * {@code docs/changes.json} says, or null when it failed. The changes nobody accepted do not
     * make it fail: they are what the editor is going to show.
     */
    static void changes(Project project, @Nullable VirtualFile catalog, JsonObject request, java.util.function.Consumer<String> done) {
        var dir = projectDir(catalog);
        var report = dir.resolve(request.has("outputPath") ? request.get("outputPath").getAsString() : "generated").resolve("docs/changes.json");
        var command = changesCommand(dir, string(request, "release"));
        ApplicationManager.getApplication().invokeLater(() -> {
            FileDocumentManager.getInstance().saveAllDocuments();
            run(project, tr("Modux: changes", "Modux: cambios"), command, () -> changes(project, catalog, request, done), urls -> {
                try {
                    done.accept(Files.readString(report));
                } catch (java.io.IOException e) {
                    tell(project, tr("There is no ", "No está ") + report, NotificationType.ERROR, Set.of());
                    done.accept(null);
                }
            }, () -> done.accept(null));
        }, project.getDisposed());
    }

    /** The editor already saved its batch. Only the automated checks are reported here. */
    static void evolve(Project project, @Nullable VirtualFile catalog, Evolution.Level level) {
        if (catalog == null || !Evolution.available(project, catalog))
            throw new IllegalStateException(evolveUnavailable());
        var model = catalog.toNioPath();
        ApplicationManager.getApplication().invokeLater(() -> runEvolution(project, catalog, model, level), project.getDisposed());
    }

    private static String evolveUnavailable() {
        return tr("Evolve needs a model and pom.xml in a trusted project.",
                "Evolve necesita un modelo y un pom.xml en un proyecto de confianza.");
    }

    /** Recheck the location and trust immediately before launch, including Run window reruns. */
    private static void runEvolution(Project project, VirtualFile catalog, Path model, Evolution.Level level) {
        if (!Evolution.available(project, catalog) || !model.equals(catalog.toNioPath())) {
            tell(project, evolveUnavailable(), NotificationType.ERROR, Set.of());
            return;
        }
        if (Evolution.unsaved(project, catalog)) {
            tell(project, tr("Evolve did not start. Save or resolve unsaved changes in this module and try again.",
                    "Evolve no se ha iniciado. Guarda o resuelve los cambios pendientes de este módulo y vuelve a intentarlo."),
                    NotificationType.WARNING, Set.of());
            return;
        }
        runWithOutput(project, "Modux: Evolve (" + level + ")", evolveCommand(model, level),
                () -> runEvolution(project, catalog, model, level), (exit, output) -> {
            if (exit == 0) {
                tell(project, tr("Automated checks passed. See target/modux-evolve.json.",
                        "Comprobaciones automáticas superadas. Consulta target/modux-evolve.json."),
                        NotificationType.INFORMATION, Set.of());
            } else {
                tell(project, tr("Evolve stopped (exit " + exit + "). See Run and check the Maven plugin supports modux:evolve.",
                        "Evolve se detuvo (código " + exit + "). Consulta Run y comprueba que el plugin de Maven admite modux:evolve."),
                        NotificationType.ERROR, Set.of());
            }
        }, () -> {});
    }

    static GeneralCommandLine evolveCommand(Path catalog, Evolution.Level level) {
        var dir = catalog.getParent();
        return commandLine(dir, maven(dir), "-B", "-N", "modux:evolve", "-Dmodux.evolve.level=" + level.name(),
                "-Dmodux.modelPath=" + Evolution.modelName(catalog));
    }

    /** What {@code modux:validate} finds in the model; {@code done} gets its report, or null when it could not run. */
    static void check(Project project, @Nullable VirtualFile catalog, java.util.function.Consumer<String> done) {
        var dir = projectDir(catalog);
        var report = dir.resolve(FINDINGS);
        ApplicationManager.getApplication().invokeLater(() -> {
            FileDocumentManager.getInstance().saveAllDocuments();
            if (busy(project)) {
                done.accept(null);
                return;
            }
            try {
                Files.deleteIfExists(report); // the one of another time would pass for this one's
            } catch (java.io.IOException e) {
                tell(project, tr("Could not replace ", "No se pudo sustituir ") + report, NotificationType.ERROR, Set.of());
                done.accept(null);
                return;
            }
            runWithOutput(project, tr("Modux: check", "Modux: comprobar"), checkCommand(dir),
                    () -> check(project, catalog, done), (exit, output) -> {
                String json = null;
                if (exit == 0 && Files.isRegularFile(report)) {
                    try {
                        json = Files.readString(report);
                    } catch (java.io.IOException unreadable) {
                        json = "";
                    }
                }
                var result = CheckResult.read(exit, output, json);
                var level = result.state() == CheckResult.State.FAILED || result.errors() > 0 || result.dangling() > 0
                        ? NotificationType.ERROR : result.state() != CheckResult.State.READY || result.warnings() > 0
                        ? NotificationType.WARNING : NotificationType.INFORMATION;
                tell(project, summary(result), level, Set.of());
                if (catalog != null) ReadAction.run(() -> ModelProblems.of(project).replace(catalog, result.report()));
                done.accept(result.report());
            }, () -> done.accept(null));
        }, project.getDisposed());
    }

    static String summary(CheckResult result) {
        if (result.state() == CheckResult.State.FAILED)
            return tr("Maven failed. See the Run window.", "Maven ha fallado. Consulta la ventana Run.");
        var counts = result.errors() < 0 ? tr("Counts unavailable.", "Recuentos no disponibles.")
                : tr("Errors: ", "Errores: ") + result.errors() + tr(", warnings: ", ", avisos: ") + result.warnings() + ".";
        if (result.dangling() > 0) counts += tr(" Dangling references: ", " Referencias sin resolver: ") + result.dangling() + ".";
        return tr("Maven finished. ", "Maven ha terminado. ") + counts + switch (result.state()) {
            case READY -> tr(" Findings report loaded.", " Informe cargado.");
            case MISSING -> tr(" No findings report. Check the Maven plugin version and Run output.",
                    " Falta el informe. Revisa la versión del plugin de Maven y la ventana Run.");
            case INCOMPATIBLE -> tr(" Unreadable or incompatible findings report. See Run.",
                    " Informe ilegible o incompatible. Consulta la ventana Run.");
            default -> throw new IllegalStateException();
        };
    }

    /** Relative to the project, in the folder git already ignores. */
    static final String FINDINGS = "target/modux-findings.json";

    /** The findings do not make it fail: they are what the editor is going to show. */
    static GeneralCommandLine checkCommand(Path dir) {
        return commandLine(dir, maven(dir), "-B", "modux:validate", "-Dmodux.validateOnly=true", "-Dmodux.report=" + dir.resolve(FINDINGS));
    }

    static GeneralCommandLine changesCommand(Path dir, @Nullable String release) {
        var command = new ArrayList<>(List.of(maven(dir), "-B", "modux:generate", "modux:changes", "-Dmodux.changes.fail=false"));
        if (release != null) {
            if (!release.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) throw new IllegalArgumentException("'" + release + "' is not a version");
            command.add("-Dmodux.changes.release=" + release);
        }
        return commandLine(dir, command.toArray(String[]::new));
    }

    /** Where Maven runs: next to the model, with its pom. */
    private static Path projectDir(@Nullable VirtualFile catalog) {
        if (catalog == null) {
            throw new IllegalStateException(tr("There is no modux/ (or .modux/) model above this view",
                    "No hay un modelo modux/ (ni .modux/) por encima de esta vista"));
        }
        var dir = Path.of(catalog.getParent().getPath());
        if (!Files.isRegularFile(dir.resolve("pom.xml"))) {
            throw new IllegalStateException(tr("To run it, " + dir + " needs a pom.xml with the modux-maven-plugin",
                    "Para ejecutarlo, " + dir + " necesita un pom.xml con el modux-maven-plugin"));
        }
        return dir;
    }

    private static String maven(Path dir) {
        var wrapper = dir.resolve(SystemInfo.isWindows ? "mvnw.cmd" : "mvnw");
        return Files.isExecutable(wrapper) ? wrapper.toString() : SystemInfo.isWindows ? "mvn.cmd" : "mvn";
    }

    /** Local, always there, then what the model declares. */
    static List<Target> targets(JsonObject request) {
        var targets = new ArrayList<Target>();
        targets.add(new Target(LOCAL, null, null));
        if (request.has("environments")) {
            for (var element : request.getAsJsonArray("environments")) {
                var env = element.getAsJsonObject();
                targets.add(new Target(env.get("name").getAsString(), string(env, "context"), string(env, "namespace")));
            }
        }
        return targets;
    }

    private static void choose(Project project, Path dir, Path output, List<Target> targets) {
        var running = project.getUserData(RUNNING);
        if (running != null && !running.isProcessTerminated()) {
            tell(project, tr("A deploy of this project is still running: see the Run window.",
                    "Ya hay un despliegue de este proyecto en marcha: míralo en la ventana Run."), NotificationType.WARNING, Set.of());
            return;
        }
        var stop = new Target("stop", null, null);
        var options = new ArrayList<>(targets);
        var canStop = Files.isRegularFile(output.resolve("docker-compose.yml"));
        if (canStop) options.add(stop);
        var last = PropertiesComponent.getInstance(project).getValue(LAST_TARGET, LOCAL);
        var step = new BaseListPopupStep<>(tr("Deploy and run", "Desplegar y ejecutar"), options) {
            @Override
            public @NotNull String getTextFor(Target target) {
                return target == stop ? tr("Stop the local system", "Parar el sistema local") : target.label();
            }

            @Override
            public PopupStep<?> onChosen(Target target, boolean finalChoice) {
                return doFinalStep(() -> {
                    if (target == stop) stopLocal(project, output);
                    else deploy(project, dir, output, target);
                });
            }
        };
        for (int i = 0; i < targets.size(); i++) if (targets.get(i).name().equals(last)) step.setDefaultOptionIndex(i);
        JBPopupFactory.getInstance().createListPopup(step).showCenteredInCurrentWindow(project);
    }

    private static void deploy(Project project, Path dir, Path output, Target target) {
        if (target.remote()) {
            var answer = Messages.showOkCancelDialog(project,
                    tr("Deploy this project to '" + target.name() + "' (" + target.where() + ")?\n\nIt replaces the version running there.",
                       "¿Desplegar este proyecto en «" + target.name() + "» (" + target.where() + ")?\n\nSustituye a la versión que haya en marcha allí."),
                    tr("Deploy and run", "Desplegar y ejecutar"), tr("Deploy", "Desplegar"), Messages.getCancelButton(),
                    Messages.getQuestionIcon());
            if (answer != Messages.OK) return;
        }
        PropertiesComponent.getInstance(project).setValue(LAST_TARGET, target.name());
        FileDocumentManager.getInstance().saveAllDocuments(); // Maven reads the model from disk
        run(project, "Modux: " + target.name(), deployCommand(dir, target.name()),
                () -> deploy(project, dir, output, target),
                urls -> tell(project, target.remote()
                        ? tr("Deployed to '" + target.name() + "'.", "Desplegado en «" + target.name() + "».")
                        : tr("The system is starting: it may take a few seconds to answer.",
                             "El sistema está arrancando: puede tardar unos segundos en responder."),
                        NotificationType.INFORMATION, urls));
    }

    private static void stopLocal(Project project, Path output) {
        run(project, tr("Modux: stop", "Modux: parar"), stopCommand(output), () -> stopLocal(project, output),
                urls -> tell(project, tr("The local system is stopped; its data is kept.",
                        "El sistema local está parado; sus datos se conservan."), NotificationType.INFORMATION, Set.of()));
    }

    /** One Maven run, so a model that does not validate never gets deployed. */
    static GeneralCommandLine deployCommand(Path dir, String environment) {
        return commandLine(dir, maven(dir), "-B", "modux:validate", "modux:generate", "modux:deploy", "-Dmodux.env=" + environment);
    }

    /** {@code stop}, not {@code down}: containers and volumes stay, and the next ▶ finds its data. */
    static GeneralCommandLine stopCommand(Path output) {
        return commandLine(output, "docker", "compose", "-f", "docker-compose.yml", "stop");
    }

    private static GeneralCommandLine commandLine(Path dir, String... command) {
        // CONSOLE: the environment of the user's shell, where mvn, docker and kubectl are on the PATH
        return new GeneralCommandLine(command)
                .withWorkDirectory(dir.toFile())
                .withCharset(StandardCharsets.UTF_8)
                .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE);
    }

    private static void run(Project project, String title, GeneralCommandLine command, Runnable again,
                            java.util.function.Consumer<Set<String>> onSuccess) {
        run(project, title, command, again, onSuccess, () -> {});
    }

    private static void run(Project project, String title, GeneralCommandLine command, Runnable again,
                            java.util.function.Consumer<Set<String>> onSuccess, Runnable onFailure) {
        runWithOutput(project, title, command, again, (exit, output) -> {
            if (exit == 0) onSuccess.accept(urls(output));
            else {
                tell(project, tr("It failed: the reason is in the Run window.",
                        "Ha fallado: el motivo está en la ventana Run."), NotificationType.ERROR, Set.of());
                onFailure.run();
            }
        }, onFailure);
    }

    static boolean busy(Project project) {
        var running = project.getUserData(RUNNING);
        if (running == null || running.isProcessTerminated()) return false;
        tell(project, tr("Modux is still running. See the Run window.",
                "Modux sigue en marcha. Consulta la ventana Run."), NotificationType.WARNING, Set.of());
        return true;
    }

    private static void runWithOutput(Project project, String title, GeneralCommandLine command, Runnable again,
                                      java.util.function.BiConsumer<Integer, String> completed, Runnable onFailure) {
        // The generator and its reports share the project output tree. Check here as well
        // as in the target picker, since an IDE rerun bypasses the picker.
        if (busy(project)) {
            onFailure.run();
            return;
        }
        OSProcessHandler process;
        try {
            process = new ColoredProcessHandler(command);
        } catch (ExecutionException e) {
            tell(project, tr("Could not start " + command.getExePath() + ": ", "No se pudo arrancar " + command.getExePath() + ": ")
                    + e.getMessage(), NotificationType.ERROR, Set.of());
            onFailure.run();
            return;
        }
        project.putUserData(RUNNING, process);
        ProcessTerminatedListener.attach(process);
        var text = new StringBuffer();
        process.addProcessListener(new ProcessListener() {
            @Override
            public void onTextAvailable(@NotNull ProcessEvent event, @NotNull Key outputType) {
                text.append(event.getText());
            }

            @Override
            public void processTerminated(@NotNull ProcessEvent event) {
                completed.accept(event.getExitCode(), text.toString());
            }
        });
        new RunContentExecutor(project, process)
                .withTitle(title)
                .withFilter(new UrlFilter(project))
                .withStop(process::destroyProcess, () -> !process.isProcessTerminated())
                .withRerun(again)
                .run(); // it starts the process notifications too
    }

    /** The URLs a deploy says it can be entered by, in order. */
    static Set<String> urls(String output) {
        var urls = new LinkedHashSet<String>();
        for (var line : output.split("\\R")) {
            var matcher = URL_LINE.matcher(line);
            if (matcher.find()) urls.add(matcher.group(1));
        }
        return urls;
    }

    private static void tell(Project project, String message, NotificationType type, Set<String> urls) {
        var notification = NotificationGroupManager.getInstance().getNotificationGroup("Modux")
                .createNotification("Modux", message, type);
        for (var url : urls) {
            notification.addAction(NotificationAction.createSimpleExpiring(tr("Open ", "Abrir ") + url, () -> BrowserUtil.browse(url)));
        }
        notification.notify(project);
    }

    private static @Nullable String string(JsonObject object, String field) {
        return object.has(field) && !object.get(field).isJsonNull() ? object.get(field).getAsString() : null;
    }

    /** English, or Spanish when the IDE is in Spanish — as the editor does. */
    private static String tr(String english, String spanish) {
        return "es".equals(DynamicBundle.getLocale().getLanguage()) ? spanish : english;
    }
}
