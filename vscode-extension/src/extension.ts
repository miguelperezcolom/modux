/** Modux in VS Code: the graphical editor of `editor/` over the model's files, and what surrounds it. */
import * as fs from 'node:fs';
import * as path from 'node:path';
import { randomBytes } from 'node:crypto';
import * as vscode from 'vscode';
import * as maven from './maven.ts';
import {
  byHand, catalogFor, codeOf, createModel, createView, defaultPackage, elementsIn, elementsOf, kind, modelAbove, problemsOf, readReport, validPackage,
  viewFor, type Element, type Report,
} from './model.ts';
import { page } from './page.ts';
import { Session, type Environment, type Ide, type RunRequest } from './session.ts';

const VIEW = 'modux.view';
const tr = (english: string, spanish: string) => (vscode.env.language.startsWith('es') ? spanish : english);
const trustedRoot = (catalog: string) => vscode.workspace.isTrusted
  ? vscode.workspace.getWorkspaceFolder(vscode.Uri.file(catalog))?.uri.fsPath : undefined;
const said = (e: unknown) => (e instanceof Error ? e.message : String(e));

/** A view open in the editor. The page has the unsaved work; this knows whether there is any. */
class View implements vscode.CustomDocument {
  readonly uri: vscode.Uri;
  readonly session: Session | undefined;
  modified = false;
  conflict = false;
  saving = false;
  panel: vscode.WebviewPanel | undefined;
  load = () => {};
  private readonly calls = new Map<number, () => void>();
  private last = 0;
  private readonly gone: (view: View) => void;

  constructor(uri: vscode.Uri, session: Session | undefined, gone: (view: View) => void) {
    this.uri = uri;
    this.session = session;
    this.gone = gone;
  }

  /** Calls one of the `window.__modux…` functions of the page, and waits for it. */
  call(name: string, ...args: unknown[]): Promise<void> {
    const { panel } = this;
    if (!panel) return Promise.resolve();
    return new Promise((resolve) => {
      this.calls.set(++this.last, resolve);
      void panel.webview.postMessage({ call: name, args, id: this.last });
    });
  }

  called(id: number): void {
    this.calls.get(id)?.();
    this.calls.delete(id);
  }

  /** The page is no longer there to answer. */
  closed(): void {
    this.panel = undefined;
    for (const id of [...this.calls.keys()]) this.called(id);
  }

  dispose(): void {
    this.closed();
    this.gone(this);
  }
}

class Modux implements vscode.CustomEditorProvider<View> {
  private readonly context: vscode.ExtensionContext;
  private readonly open = new Map<string, View>();
  private readonly changed = new vscode.EventEmitter<vscode.CustomDocumentContentChangeEvent<View>>();
  readonly onDidChangeCustomDocument = this.changed.event;
  private readonly problems = vscode.languages.createDiagnosticCollection('modux');
  /** What each model has listed in Problems. */
  private readonly listed = new Map<string, vscode.Uri[]>();
  private readonly running = new Set<string>();

  constructor(context: vscode.ExtensionContext) {
    this.context = context;
    context.subscriptions.push(this.changed, this.problems);
  }

  // ── the editor ───────────────────────────────────────────────────────────

  openCustomDocument(uri: vscode.Uri): View {
    const ide: Ide = {
      modified: (modified, conflict) => this.modified(view, modified, conflict),
      openView: (file) => void this.openView(file),
      openCode: (element) => void this.openCode(element),
      openPage: (file) => void this.openPage(file),
      run: (catalog, request) => { const dir = this.projectDir(catalog); void this.run(dir, request); },
      trustedRoot,
      evolve: (catalog, risk) => {
        const dir = this.projectDir(catalog);
        const dirty = vscode.workspace.textDocuments.filter(d => d.isDirty && d.uri.scheme === 'file').map(d => d.uri.fsPath);
        for (const other of this.open.values()) if (other.modified) dirty.push(other.uri.fsPath);
        if (maven.unsaved(dir, dirty)) throw new Error(tr(
          'Evolve did not start. Save or resolve unsaved changes in this module and try again.',
          'Evolve no se ha iniciado. Guarda o resuelve los cambios pendientes de este módulo y vuelve a intentarlo.'));
        void this.evolve(catalog, dir, risk).catch((e) => vscode.window.showErrorMessage(`Modux: ${said(e)}`));
      },
      check: (catalog) => { const dir = this.projectDir(catalog); void this.check(catalog, dir).then((report) => view.call('__moduxFindings', report ?? null)); },
      changes: (catalog, request) => {
        const dir = this.projectDir(catalog), command = maven.changes(dir, request.release);
        void this.changes(dir, request, command).then((report) => view.call('__moduxChanges', report));
      },
    };
    // the other side of a comparison is not a file of this disk: it is only shown
    const session = uri.scheme === 'file' ? new Session(uri.fsPath, ide) : undefined;
    const view: View = new View(uri, session, (gone) => { if (this.open.get(uri.fsPath) === gone) this.open.delete(uri.fsPath); });
    if (session) this.open.set(uri.fsPath, view);
    return view;
  }

  async resolveCustomEditor(view: View, panel: vscode.WebviewPanel): Promise<void> {
    const { session } = view, { webview } = panel;
    if (!session) {
      const text = new TextDecoder().decode(await vscode.workspace.fs.readFile(view.uri));
      webview.html = `<!doctype html><pre>${text.replace(/[&<>]/g, (c) => `&#${c.charCodeAt(0)};`)}</pre>`;
      return;
    }
    const bundle = vscode.Uri.joinPath(this.context.extensionUri, 'dist', 'editor');
    webview.options = { enableScripts: true, localResourceRoots: [bundle] };
    view.panel = panel;
    const reload = new Later(() => void view.call('__moduxReload'));
    const watching: vscode.Disposable[] = [reload];
    webview.onDidReceiveMessage((message: { ask?: number; request?: { op: string }; called?: number }) => {
      if (message.called) return view.called(message.called);
      if (!message.ask || !message.request) return;
      let answer: object;
      try { answer = { answer: message.ask, value: session.handle(message.request) ?? null }; }
      catch (e) { answer = { answer: message.ask, error: said(e) }; }
      void webview.postMessage(answer);
    }, undefined, watching);
    if (session.catalog) {
      const watcher = vscode.workspace.createFileSystemWatcher(new vscode.RelativePattern(vscode.Uri.file(session.catalog), '**/*.{yaml,yml}'));
      const seen = (uri: vscode.Uri) => { if (session.foreign(uri.fsPath)) reload.ask(); };
      watching.push(watcher, watcher.onDidChange(seen), watcher.onDidCreate(seen), watcher.onDidDelete(seen));
    }
    panel.onDidDispose(() => { view.closed(); watching.forEach((d) => d.dispose()); });
    view.load = () => {
      session.restart();
      webview.html = page({
        script: String(webview.asWebviewUri(vscode.Uri.joinPath(bundle, 'modux-editor.js'))), source: webview.cspSource,
        nonce: randomBytes(16).toString('hex'), language: vscode.env.language,
      });
    };
    view.load();
  }

  /** The editor saves by itself a moment after each edit: then VS Code is told, so the tab does not look unsaved. */
  private modified(view: View, modified: boolean, conflict: boolean): void {
    const before = view.modified;
    view.modified = modified;
    view.conflict = modified && conflict;
    if (modified && !before) this.changed.fire({ document: view });
    if (!modified && before && !view.saving) void vscode.workspace.save(view.uri);
  }

  async saveCustomDocument(view: View): Promise<void> {
    if (!view.session) return;
    view.saving = true;
    try {
      // also with nothing to save: that is how a view drawn before gets its image
      if (view.modified || view.panel?.active) await view.call('__moduxSave');
    } finally { view.saving = false; }
    if (view.conflict) throw new Error(tr('The model changed on disk: choose in the diagram which edits to keep.', 'El modelo ha cambiado en el disco: elige en el diagrama qué cambios conservar.'));
    if (view.modified) throw new Error(tr('The view could not be saved: the diagram says why.', 'No se pudo guardar la vista: el motivo está en el diagrama.'));
  }

  async saveCustomDocumentAs(view: View, destination: vscode.Uri): Promise<void> {
    await this.saveCustomDocument(view);
    await vscode.workspace.fs.copy(view.uri, destination, { overwrite: true });
  }

  async revertCustomDocument(view: View): Promise<void> {
    view.modified = view.conflict = false;
    view.load();
  }

  /** The unsaved work is in the page and is saved within two seconds: there is nothing else to keep. */
  async backupCustomDocument(view: View, context: vscode.CustomDocumentBackupContext): Promise<vscode.CustomDocumentBackup> {
    if (view.modified && !view.conflict) await view.call('__moduxSave');
    return { id: context.destination.toString(), delete: () => {} };
  }

  private async openView(file: string): Promise<void> {
    await vscode.commands.executeCommand('vscode.openWith', vscode.Uri.file(file), VIEW);
  }

  // ── finding, and going to the code and back ──────────────────────────────

  /** Opens a view with the element selected; without a view, its YAML. */
  private async show(element: Element): Promise<void> {
    const file = viewFor(element, new Set(this.open.keys()));
    if (!file) { await vscode.window.showTextDocument(vscode.Uri.file(element.file)); return; }
    await this.openView(file);
    const view = this.open.get(file);
    if (view?.session?.show(element.id)) await view.call('__moduxShow', element.id);
  }

  private async catalogs(): Promise<string[]> {
    const projects = await vscode.workspace.findFiles('**/{.modux,modux}/projects/*.yaml', '**/{node_modules,target}/**');
    return [...new Set(projects.map((uri) => path.dirname(path.dirname(uri.fsPath))))].sort();
  }

  /** The model of what is being looked at; else the only one, or the one chosen. */
  private async catalog(): Promise<string | undefined> {
    const input = vscode.window.tabGroups.activeTabGroup.activeTab?.input;
    const file = input instanceof vscode.TabInputCustom || input instanceof vscode.TabInputText ? input.uri.fsPath : undefined;
    const here = file && modelAbove(file);
    if (here) return here;
    const all = await this.catalogs();
    if (!all.length) void vscode.window.showInformationMessage(tr('There is no Modux model in this folder. Create one with «Modux: New Model».', 'No hay ningún modelo de Modux en esta carpeta. Crea uno con «Modux: Nuevo modelo».'));
    if (all.length < 2) return all[0];
    return (await vscode.window.showQuickPick(all.map((catalog) => ({ label: vscode.workspace.asRelativePath(path.dirname(catalog)), catalog })), { title: tr('Which model?', '¿Qué modelo?') }))?.catalog;
  }

  async find(): Promise<void> {
    const catalog = await this.catalog();
    if (!catalog) return;
    const items = elementsIn(catalog).map((element) => ({ label: element.name, description: kind(element.type), element })).sort((a, b) => a.label.localeCompare(b.label));
    const chosen = await vscode.window.showQuickPick(items, { placeHolder: tr('Name or type of an element', 'Nombre o tipo de un elemento'), matchOnDescription: true });
    if (chosen) await this.show(chosen.element);
  }

  async showFrom(uri?: vscode.Uri): Promise<void> {
    const file = (uri ?? vscode.window.activeTextEditor?.document.uri)?.fsPath;
    const elements = file ? elementsOf(file) : [];
    if (!elements.length) { void vscode.window.showInformationMessage(tr('No element of the model gives this file.', 'Ningún elemento del modelo da lugar a este fichero.')); return; }
    const chosen = elements.length === 1 ? { element: elements[0] } : await vscode.window.showQuickPick(
      elements.map((element) => ({ label: element.name, description: `${kind(element.type)} · ${element.id}`, element })), { title: tr('Which element?', '¿Qué elemento?') });
    if (chosen) await this.show(chosen.element);
  }

  private async openPage(file: string): Promise<void> {
    const opened = await vscode.env.openExternal(vscode.Uri.file(file));
    // VS Code over SSH or in a container has no browser that sees this file
    if (!opened) void vscode.window.showInformationMessage(tr(`The page of the view is in ${file}`, `La página de la vista está en ${file}`));
  }

  private async openCode(element: Element): Promise<void> {
    const sources = codeOf(element);
    if (!sources.length) {
      void vscode.window.showInformationMessage(tr('There are no classes of this element yet. Generate the code first (Run).', 'Todavía no hay clases de este elemento. Genera antes el código (Ejecutar).'));
      return;
    }
    const chosen = sources.length === 1 ? { file: sources[0] } : await vscode.window.showQuickPick(sources.map((file) => ({
      label: path.basename(file, '.java'), description: byHand(file) ? tr('written by hand', 'escrito a mano') : '', detail: vscode.workspace.asRelativePath(path.dirname(file)), file,
    })), { title: tr('Its code', 'Su código'), matchOnDetail: true });
    if (chosen) await vscode.window.showTextDocument(vscode.Uri.file(chosen.file));
  }

  // ── Maven ────────────────────────────────────────────────────────────────

  private projectDir(catalog: string): string {
    const dir = path.dirname(catalog);
    if (!fs.existsSync(path.join(dir, 'pom.xml'))) throw new Error(tr(`To run it, ${dir} needs a pom.xml with the modux-maven-plugin`, `Para ejecutarlo, ${dir} necesita un pom.xml con el modux-maven-plugin`));
    if (this.running.has(dir)) throw new Error(tr('Maven is still running for this model: see the terminal.', 'Maven sigue en marcha con este modelo: míralo en la terminal.'));
    return dir;
  }

  /** Runs it in a terminal; whether it ended well. */
  private async execute(name: string, project: string, { dir, command, args }: maven.Command): Promise<boolean> {
    if (this.running.has(project)) return false; // another task may have started while choosing a target
    const strong = (value: string) => ({ value, quoting: vscode.ShellQuoting.Strong });
    const folder = vscode.workspace.getWorkspaceFolder(vscode.Uri.file(dir));
    const task = new vscode.Task({ type: 'shell', modux: name, module: dir }, folder ?? vscode.TaskScope.Workspace, name, 'Modux', new vscode.ShellExecution(strong(command), args.map(strong), { cwd: dir }), []);
    task.presentationOptions = { reveal: vscode.TaskRevealKind.Always, panel: vscode.TaskPanelKind.Dedicated, clear: true };
    this.running.add(project);
    const done: vscode.Disposable[] = [];
    try {
      return await new Promise<boolean>((resolve, reject) => {
        // A very short task can finish before executeTask resolves. Match its actual execution
        // without changing the task definition on every run, so Dedicated can reuse its terminal.
        let mine: vscode.TaskExecution | undefined;
        const early = new Map<vscode.TaskExecution, boolean>();
        const finish = (execution: vscode.TaskExecution, passed: boolean) => {
          if (mine === execution) resolve(passed);
          else if (!mine && !early.has(execution)) early.set(execution, passed);
        };
        done.push(vscode.tasks.onDidEndTaskProcess(e => finish(e.execution, e.exitCode === 0)));
        done.push(vscode.tasks.onDidEndTask(e => setTimeout(() => finish(e.execution, false), 500)));
        vscode.tasks.executeTask(task).then(execution => {
          mine = execution;
          if (early.has(execution)) resolve(early.get(execution)!);
          early.clear();
        }, reject);
      });
    } catch (e) {
      void vscode.window.showErrorMessage(`Modux: ${said(e)}`);
      return false;
    } finally {
      this.running.delete(project);
      done.forEach((d) => d.dispose());
    }
  }

  private failed(): void {
    void vscode.window.showErrorMessage(tr('Modux: it failed. The reason is in the terminal.', 'Modux: ha fallado. El motivo está en la terminal.'));
  }

  /** The editor already saved its batch. Only the automated checks are reported here. */
  private async evolve(catalog: string, dir: string, risk: maven.Level): Promise<void> {
    const passed = await this.execute(`Modux: Evolve (${risk})`, dir, maven.evolve(catalog, risk));
    if (passed) {
      void vscode.window.showInformationMessage(tr('Automated checks passed. See target/modux-evolve.json.',
        'Comprobaciones automáticas superadas. Consulta target/modux-evolve.json.'));
    } else {
      void vscode.window.showErrorMessage(tr('Evolve stopped. See the terminal and check the Maven plugin supports modux:evolve.',
        'Evolve se detuvo. Consulta la terminal y comprueba que el plugin de Maven admite modux:evolve.'));
    }
  }

  private async check(catalog: string, dir: string): Promise<Report | undefined> {
    await vscode.workspace.saveAll(false);
    if (this.running.has(dir)) {
      void vscode.window.showWarningMessage(tr('Modux is still running. See the terminal.', 'Modux sigue en marcha. Consulta la terminal.'));
      return undefined;
    }
    const file = path.join(dir, maven.FINDINGS);
    fs.rmSync(file, { force: true }); // the one of another time would pass for this one's
    const well = await this.execute(tr('Modux: check', 'Modux: comprobar'), dir, maven.check(dir));
    const report = well && fs.existsSync(file) ? readReport(fs.readFileSync(file, 'utf8')) : undefined;
    this.list(catalog, report);
    if (!well) this.failed();
    else if (!report) void vscode.window.showWarningMessage(tr('Modux: there is no report that can be read. Check the version of the Maven plugin.', 'Modux: no hay un informe que se pueda leer. Revisa la versión del plugin de Maven.'));
    else {
      const count = (severity: string) => report.findings.filter((f) => f.severity === severity).length;
      const text = tr(`Modux: ${count('ERROR')} errors, ${count('WARNING')} warnings.`, `Modux: ${count('ERROR')} errores, ${count('WARNING')} avisos.`);
      void (count('ERROR') ? vscode.window.showErrorMessage(text) : vscode.window.showInformationMessage(text));
    }
    return report;
  }

  /** Replaces what Problems says of a model. Without a report nothing is known, so nothing is listed. */
  private list(catalog: string, report: Report | undefined): void {
    this.listed.get(catalog)?.forEach((uri) => this.problems.delete(uri));
    const found = (report ? problemsOf(catalog, report) : []).map(({ file, text, rule, error }): [vscode.Uri, vscode.Diagnostic[]] => {
      const diagnostic = new vscode.Diagnostic(new vscode.Range(0, 0, 0, 0), text, error ? vscode.DiagnosticSeverity.Error : vscode.DiagnosticSeverity.Warning);
      diagnostic.source = 'modux';
      diagnostic.code = rule;
      return [vscode.Uri.file(file), [diagnostic]];
    });
    this.problems.set(found); // several of the same file are put together
    this.listed.set(catalog, found.map(([uri]) => uri));
  }

  async checkHere(): Promise<void> {
    const catalog = await this.catalog();
    if (!catalog) return;
    for (const view of this.open.values()) if (view.modified) await this.saveCustomDocument(view);
    await this.check(catalog, this.projectDir(catalog));
  }

  private async changes(dir: string, request: RunRequest, command: maven.Command): Promise<unknown> {
    await vscode.workspace.saveAll(false);
    const file = path.join(path.resolve(dir, request.outputPath ?? 'generated'), 'docs', 'changes.json');
    if (!await this.execute(tr('Modux: changes', 'Modux: cambios'), dir, command)) { this.failed(); return null; }
    try { return JSON.parse(fs.readFileSync(file, 'utf8')); }
    catch { void vscode.window.showErrorMessage(tr(`Modux: cannot read ${file}`, `Modux: no se puede leer ${file}`)); return null; }
  }

  /** Asks where every time, the last answer first, so the target is never implied. */
  private async run(dir: string, request: RunRequest): Promise<void> {
    const output = path.resolve(dir, request.outputPath ?? 'generated'), remembered = `modux.target:${dir}`;
    const where = (e: Environment) => (e.context ? `Kubernetes ${e.context}${e.namespace ? ` / ${e.namespace}` : ''}` : tr('Docker on this machine', 'Docker de esta máquina'));
    const last = this.context.workspaceState.get<string>(remembered);
    const targets: Environment[] = [{ name: 'local' }, ...(request.environments ?? [])].sort((a, b) => Number(b.name === last) - Number(a.name === last));
    const options: (vscode.QuickPickItem & { target?: Environment })[] = targets.map((target) => ({ label: target.name, description: where(target), target }));
    if (fs.existsSync(path.join(output, 'docker-compose.yml'))) options.push({ label: tr('Stop the local system', 'Parar el sistema local'), description: tr('its data is kept', 'sus datos se conservan') });
    const chosen = await vscode.window.showQuickPick(options, { title: tr('Deploy and run', 'Desplegar y ejecutar') });
    if (!chosen) return;
    const { target } = chosen;
    if (!target) {
      if (!await this.execute(tr('Modux: stop', 'Modux: parar'), dir, maven.stop(output))) this.failed();
      return;
    }
    if (target.context) {
      const deploy = tr('Deploy', 'Desplegar');
      const answer = await vscode.window.showWarningMessage(tr(`Deploy this project to '${target.name}' (${where(target)})?`, `¿Desplegar este proyecto en «${target.name}» (${where(target)})?`),
        { modal: true, detail: tr('It replaces the version running there.', 'Sustituye a la versión que haya en marcha allí.') }, deploy);
      if (answer !== deploy) return;
    }
    await this.context.workspaceState.update(remembered, target.name);
    try {
      const command = maven.deploy(dir, target);
      await vscode.workspace.saveAll(false);
      if (!await this.execute(`Modux: ${target.name}`, dir, command)) return this.failed();
      void vscode.window.showInformationMessage(tr('Modux: deployed. Its addresses are at the end of the terminal.', 'Modux: desplegado. Sus direcciones están al final de la terminal.'));
    } catch (e) { void vscode.window.showErrorMessage(`Modux: ${said(e)}`); }
  }

  // ── new ──────────────────────────────────────────────────────────────────

  private folder(uri?: vscode.Uri): string | undefined {
    const dir = uri?.fsPath ?? vscode.workspace.workspaceFolders?.[0]?.uri.fsPath;
    if (!dir) void vscode.window.showInformationMessage(tr('Open a folder first.', 'Abre antes una carpeta.'));
    return dir;
  }

  async newModel(uri?: vscode.Uri): Promise<void> {
    const dir = this.folder(uri);
    if (!dir) return;
    if (catalogFor(dir)) { void vscode.window.showInformationMessage(tr('There is a model here already: create a view of it.', 'Aquí ya hay un modelo: crea una vista suya.')); return; }
    const title = tr('New Modux Model', 'Nuevo modelo Modux');
    const name = await vscode.window.showInputBox({ title, prompt: tr('Project name', 'Nombre del proyecto'), value: path.basename(dir), validateInput: (v) => (v.trim() ? null : tr('Enter a name', 'Introduce un nombre')) });
    if (!name) return;
    const packageName = await vscode.window.showInputBox({ title, prompt: tr('Java package', 'Paquete Java'), value: defaultPackage(name), validateInput: (v) => (validPackage(v) ? null : tr('Invalid Java package', 'Paquete Java no válido')) });
    if (!packageName) return;
    const maven = { label: tr('Add a Maven project (pom.xml)', 'Añadir un proyecto Maven (pom.xml)'), description: tr('to check, generate and run', 'para comprobar, generar y ejecutar'), picked: true };
    const format = { label: tr('Enable Java formatting', 'Activar el formato de Java'), description: '.mvn/jvm.config', picked: false };
    const view = { label: tr('Open a first view', 'Abrir una primera vista'), picked: true };
    const chosen = await vscode.window.showQuickPick<vscode.QuickPickItem>([...(fs.existsSync(path.join(dir, 'pom.xml')) ? [] : [maven, format]), view], { title, canPickMany: true });
    if (!chosen) return;
    createModel(dir, { name, packageName, maven: chosen.includes(maven), format: chosen.includes(format), version: this.context.extension.packageJSON.version as string });
    await hasModel(true);
    if (chosen.includes(view)) await this.openView(createView(dir, name.trim().replaceAll('/', '-')));
  }

  async newView(uri?: vscode.Uri): Promise<void> {
    const dir = this.folder(uri);
    if (!dir) return;
    if (!catalogFor(dir)) { void vscode.window.showInformationMessage(tr('Create a Modux model first.', 'Crea antes un modelo de Modux.')); return; }
    const name = await vscode.window.showInputBox({ title: tr('New Modux View', 'Nueva vista Modux'), prompt: tr('View name or relative path (e.g. views/sales/Overview)', 'Nombre o ruta relativa (p. ej. views/ventas/Resumen)') });
    if (name?.trim()) await this.openView(createView(dir, name));
  }

  /** The menus are only shown where there is a model. */
  async look(): Promise<void> { await hasModel((await this.catalogs()).length > 0); }
}

const hasModel = (value: boolean) => vscode.commands.executeCommand('setContext', 'modux.hasModel', value);

/** Once for a burst of changes, as a checkout makes. */
class Later {
  private timer: NodeJS.Timeout | undefined;
  private readonly action: () => void;
  constructor(action: () => void) { this.action = action; }
  ask(): void { clearTimeout(this.timer); this.timer = setTimeout(this.action, 200); }
  dispose(): void { clearTimeout(this.timer); }
}

export function activate(context: vscode.ExtensionContext): void {
  const modux = new Modux(context);
  const command = (name: string, action: (uri?: vscode.Uri) => Promise<void>) => vscode.commands.registerCommand(name, async (uri?: vscode.Uri) => {
    try { await action(uri instanceof vscode.Uri ? uri : undefined); } catch (e) { void vscode.window.showErrorMessage(`Modux: ${said(e)}`); }
  });
  context.subscriptions.push(
    vscode.window.registerCustomEditorProvider(VIEW, modux, { webviewOptions: { retainContextWhenHidden: true } }),
    command('modux.newModel', (uri) => modux.newModel(uri)),
    command('modux.newView', (uri) => modux.newView(uri)),
    command('modux.find', () => modux.find()),
    command('modux.check', () => modux.checkHere()),
    command('modux.show', (uri) => modux.showFrom(uri)),
  );
  void modux.look();
}
