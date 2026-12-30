/**
 * The Archi-style editor as an IDE plugin hosts it.
 *
 * Same plumbing as {@link ModuxEditorIde} — load the catalog into a ModelStore, apply commands to
 * it, buffer writes, flush on save — but it draws the model with the Archi UX (`<archi-shell>`)
 * instead of `<modux-editor>`. A view is FREE-FORM (no specialized builders): the catalog is the
 * source of truth, and the view document only says WHICH elements it shows and where. The user
 * decides what to include; adding an element creates it in the catalog AND drops it on the view,
 * deleting from the view keeps it in the catalog.
 */

import { DesignReview } from './design-review.js';
import { applyReview, type Review } from '../store/design-review.js';
import './design-review.js';
import { Evolve } from './evolve.js';
import './evolve.js';
import { parse, stringify } from 'yaml';
import { LitElement, css, html, nothing } from 'lit';
import { customElement, state } from 'lit/decorators.js';
import type { ModuxModel } from '../model.js';
import { autoLayout } from '../autolayout.js';
import { viewEdges } from '../archi-prototype/view-edges.js';
import { normalizeViewLayout, type ViewLayout } from '../scene.js';
import { applyAll, CommandError } from '../store/apply.js';
import { project } from '../store/project.js';
import { changedSince, describeClash, mergeInto, mergeView, same, type Clash, type Side, type Snapshot } from '../store/merge.js';
import { ModelStore, normalize } from '../store/store.js';
import { flush, loadTree, pathOf } from '../store/tree.js';
import {
  hostBridge, ideFileSystem, readFresh, refreshed, listViews, readView, viewFile, writeView, writeViewImage, writeViewPage, type Bridge, type IdeFileSystem,
} from './ide-fs.js';
import { EditHistory, UndoConflict, type Step } from './edit-history.js';
import { runRequest } from './run-request.js';
import '../archi-prototype/archi-shell.js';
import type { ArchiShell } from '../archi-prototype/archi-shell.js';
import '../archi-prototype/changes-panel.js';
import type { Acceptance, ChangesReport } from '../archi-prototype/changes-panel.js';
import '../archi-prototype/findings-panel.js';
import '../archi-prototype/matrix-panel.js';
import '../archi-prototype/timeline-panel.js';
import '../archi-prototype/story-panel.js';
import '../archi-prototype/workshop-panel.js';
import type { Conversion } from '../store/sketches.js';
import type { Declaration, FieldFix, FindingsReport } from '../archi-prototype/findings-panel.js';
import { LanguageController, t } from '../i18n/index.js';

/** One member of a free-form view: an element id and where it sits on the canvas. */
type ViewMember = { id: string; x: number; y: number; w: number; h: number; fill?: string; open?: boolean };

/** What undo restores of the view: its members, and the bends given to its connections. */
interface ViewState { members: ViewMember[]; bends: ArchiShell['bends'] }

/**
 * The view document (§12): self-contained members + geometry. The Archi shell wants members with
 * their geometry inline ({@link ViewMember}); the document keeps ids and geometry separate (member
 * list + a `nodes`/`sizes` map), the shared on-disk shape. This host translates between the two.
 */
interface ViewDoc {
  viewId?: string;
  name?: string;
  memberIds?: string[];
  geometry?: ViewLayout;
}

/** What the canvas draws each of these as; a use case is that or a policy. */
const DRAWN_AS: Record<string, string> = {
  domainEvents: 'event', integrationEvents: 'integration-event', applicationEvents: 'event', roles: 'person',
  aggregates: 'aggregate', models: 'model', entities: 'entity', readModels: 'read-model', externalSystems: 'external-system',
};

/** Paths from here are relative to the model root: the host is already rooted there. */
const ROOT = '';
/** Archi's default element size, the same the palette drops elements at. */
const DEFAULT_W = 120;
const DEFAULT_H = 55;

/**
 * When the focus may have moved. Between two fields of one shadow root the document gets no focus event
 * at all, so the click or the key that moved it is what tells; and while it moves nothing has it yet.
 */
const FOCUS_MOVES = ['focusin', 'focusout', 'pointerup', 'keyup'] as const;

@customElement('modux-archi-ide')
export class ModuxArchiIde extends LitElement {
  static styles = css`
    :host { display: block; height: 100%; }
    .banner {
      padding: 0.5rem 0.75rem;
      font: 13px/1.4 system-ui, sans-serif;
      background: #fdf2f2;
      color: #8a1f1f;
      border-bottom: 1px solid #f0c9c9;
    }
    .banner ul { margin: 0.25rem 0; padding-left: 1.25rem; max-height: 9rem; overflow: auto; }
    archi-shell { height: 100%; }
  `;

  readonly _i18n = new LanguageController(this, { root: true });

  @state() private model: ModuxModel | null = null;
  @state() private members: ViewMember[] = [];
  private initialBends: ViewLayout['edges'] = {};
  @state() private error: string | null = null;
  /** The changes screen: closed (undefined), waiting for Maven (null), or what it said. */
  @state() private changes: ChangesReport | null | undefined;
  @state() private matrix = false;
  @state() private timeline = false;
  /** The workshop or the story whose board is open. */
  @state() private workshop?: string;
  /** What the check found, the same way. */
  @state() private findings: FindingsReport | null | undefined;

  private store = new ModelStore();
  private fs: IdeFileSystem | null = null;
  private doc: ViewDoc = {};

  /** One history for the view and the model: a gesture that changes both is undone at once. */
  private readonly history = new EditHistory<ViewState>();

  /** Serializes edits: a command must land before the next one reads the store. */
  private chain: Promise<void> = Promise.resolve();

  override connectedCallback(): void {
    super.connectedCallback();
    void this.load();
  }

  private async load(): Promise<void> {
    const bridge = hostBridge();
    if (!bridge) {
      this.error = t('hosts.ide.noBridge');
      return;
    }
    this.fs = ideFileSystem(bridge);
    try {
      this.doc = (parse(await readView(bridge)) as ViewDoc) ?? {};
      this.viewBase = structuredClone(this.doc);
      this.store = await loadTree(this.fs, ROOT);
      this.base = this.store.toData();
      this.initialBends = normalizeViewLayout(this.doc.geometry).edges;
      this.members = await this.membersFromDoc();
      // The IDE host calls these: Ctrl+S (native save), Cmd/Ctrl+Z / Shift+Z (undo/redo) and
      // Cmd/Ctrl+C / V (copy/paste) — macOS IntelliJ grabs all these keys before the webview, so
      // the plugin re-dispatches them through here (see EditorBridge).
      const w = window as unknown as {
        __moduxSave?: () => void; __moduxUndo?: () => void; __moduxRedo?: () => void;
        __moduxCopy?: () => void; __moduxPaste?: () => void; __moduxReload?: () => void;
      };
      const shell = () => this.renderRoot.querySelector<Evolve>('modux-evolve')?.isOpen ? null : this.shell;
      w.__moduxSave = this.boundSave;
      w.__moduxUndo = () => shell()?.hostUndo();
      w.__moduxRedo = () => shell()?.hostRedo();
      w.__moduxCopy = () => shell()?.hostCopy();
      w.__moduxPaste = () => shell()?.hostPaste();
      // Another view saved a catalog change: re-read the model from disk so this view reflects it
      // (the plugin calls this after any OTHER editor on the same catalog flushes).
      w.__moduxReload = () => void this.reloadFromDisk();
      (window as { __moduxChanges?: unknown }).__moduxChanges = (report: ChangesReport | null) => { this.changes = report ?? undefined; };
      (window as { __moduxFindings?: unknown }).__moduxFindings = (report: FindingsReport | null) => { this.findings = report ?? undefined; };
      // Tell the host when a text field is focused so it lets native copy/paste through there
      // instead of routing the clipboard keys to the canvas.
      for (const type of FOCUS_MOVES) document.addEventListener(type, this.onFocusMove, true);
      this.refresh();
      // what the IDE was asked to show (Search Everywhere), now or while this view was opening
      (window as { __moduxShow?: unknown }).__moduxShow = this.show;
      const asked = await bridge({ op: 'ready' }) as string | null;
      if (asked) { await this.updateComplete; this.show(asked); }
      console.info(`modux archi: vista abierta — corte=${this.doc.viewId ?? '(todo)'} — ${summary(this.store)}`);
    } catch (e) {
      this.error = t('hosts.ide.openViewFailed', { message: message(e) });
      console.error(`modux archi: no se pudo abrir la vista: ${message(e)}`);
    }
  }

  private readonly show = (id: string) => this.shell?.hostShow(id);

  /** The document's members with their geometry folded back in, for the shell. */
  private async membersFromDoc(): Promise<ViewMember[]> {
    const geom = normalizeViewLayout(this.doc.geometry);
    const ids = this.doc.memberIds ?? [];
    const members = ids.map((id, i) => {
      const pos = geom.nodes[id];
      const size = geom.sizes?.[id];
      return {
        id,
        x: pos?.x ?? 140 + (i % 4) * 260,   // auto-grid anything without saved geometry
        y: pos?.y ?? 120 + Math.floor(i / 4) * 180,
        w: size?.w ?? DEFAULT_W,
        h: size?.h ?? DEFAULT_H,
        ...(geom.fills?.[id] ? { fill: geom.fills[id] } : {}),
        ...(geom.expanded?.includes(id) ? { open: true } : {}),
      };
    });
    // Group an unplaced analysis by the links between requirements and their resolvers.
    // Once a view has coordinates, opening it must never move the user's drawing.
    if (!ids.some(id => geom.nodes[id]) && this.store.all('requirements').length) {
      const edges = viewEdges(project(this.store), new Map(ids.map(id => [id, null])));
      if (edges.some(edge => edge.kind === 'realization')) {
        const nodes = members.map(m => ({ ...m, label: m.id, kind: 'box' }));
        const layout = await autoLayout({ nodes, edges }).catch(() => null);
        if (layout && ids.every(id => layout.nodes[id])) return members.map(m => ({ ...m, ...layout.nodes[m.id] }));
      }
    }
    return members;
  }

  /** Re-derive the catalog projection the shell draws. */
  private refresh(): void {
    this.model = project(this.store);
  }

  /** The model and the view as they were last on disk: what an edit here and one from outside both started from. */
  private base: Snapshot = {};
  private viewBase: ViewDoc = {};
  /** What this session and the disk both changed: nothing is saved until somebody says which stays. */
  @state() private clashes: Clash[] = [];
  @state() private reloadFailure = '';
  private notification = 0;

  /**
   * The model changed outside this view: another view, a git pull, an agent. Queued behind the edits
   * already made; what is unsaved here is merged with it.
   */
  private reloadFromDisk(): Promise<void> {
    const revision = ++this.notification;
    this.chain = this.chain.then(async () => {
      if (revision === this.notification) await this.takeDisk();
    });
    return this.chain;
  }

  /** Read the disk and bring the unsaved edits to it. Runs on the chain. False when it has to wait for an answer. */
  private async takeDisk(chosen?: Side): Promise<boolean> {
    const bridge = hostBridge();
    if (!bridge) return false;
    try {
      const target = ideFileSystem(bridge);
      await refreshed(bridge);
      const [disk, viewText] = [await loadTree(target, ROOT), await readView(bridge)];
      const base = disk.toData(), viewBase = (parse(viewText) as ViewDoc) ?? {};
      const clashes = mergeInto(disk, this.base, this.store, chosen);
      // from here on nothing waits: a drag cannot slip in between reading the view and replacing it
      const drawn = this.dirty ? this.currentDoc() : this.viewBase;
      const merged = mergeView(this.viewBase, drawn, viewBase, chosen);
      this.reloadFailure = '';
      if (!chosen && clashes.length + merged.clashes.length) {
        this.clashes = [...clashes, ...merged.clashes.map((c) => this.inView(c))];
        void bridge({ op: 'setModified', modified: true, conflict: true });
        return false;
      }
      const unsaved = changedSince(base, disk).length > 0;
      await flush(target, ROOT, disk); // only queues; what the migration of an old model moved goes too
      this.store = disk;
      this.fs = target;
      this.base = base;
      if (!same(merged.view, normalize(drawn))) await this.showView(merged.view);
      this.viewBase = viewBase;
      this.refresh();
      const answered = this.clashes.length > 0;
      this.clashes = [];
      if (answered) void bridge({ op: 'setModified', modified: true, conflict: false });
      if (unsaved || this.dirty) this.markDirty();
      return true;
    } catch (e) {
      this.reloadFailure = message(e);
      return false;
    }
  }

  private async showView(doc: ViewDoc): Promise<void> {
    this.doc = doc;
    this.initialBends = normalizeViewLayout(doc.geometry).edges;
    this.members = await this.membersFromDoc();
    if (this.shell) this.shell.bends = this.initialBends;
  }

  /** A clash in the drawing, told with the name of the box and not with the keys of the file. */
  private inView(clash: Clash): Clash {
    const [, , id] = clash.path;
    const element = id && this.store.types().map((type) => this.store.get(type, id)).find(Boolean);
    const name = element && typeof element.name === 'string' ? element.name : id;
    return { ...clash, path: [t('hosts.ide.thisView'), ...(name ? [name, ...clash.path.slice(3)] : clash.path)] };
  }

  private choose(side: Side): void {
    this.chain = this.chain.then(async () => { await this.takeDisk(side); });
  }

  /**
   * Whether the disk still says what this session started from, in the files about to be written.
   * The notice of a change may be late, and a save writes whole files: without looking, it would
   * erase what somebody else wrote a moment ago.
   */
  private async diskMoved(bridge: Bridge): Promise<boolean> {
    const moved = await Promise.all(changedSince(this.base, this.store).map(async ({ type, id, was }) =>
      !same(was, await readFresh(bridge, pathOf(type, id)))));
    return moved.some(Boolean)
      || !same(normalize(this.viewBase), normalize((parse(await readView(bridge)) as ViewDoc) ?? {}));
  }

  /** A command from the shell (add/rename/relate/…): apply to the store on the edit chain. */
  private onCommand(event: CustomEvent): void {
    const { command } = event.detail;
    // the name field sends one rename per keystroke: undo takes back the name, not a letter
    const step = this.history.step(this.viewState(),
      command.kind === 'rename-element' ? `rename:${command.type}/${command.id}` : undefined);
    this.chain = this.chain.then(() => this.run(command, step));
  }

  private readonly commitReview = (plan: Review) => {
    const task = this.chain.then(async () => {
      if (!this.fs) throw Error('Catalog unavailable');
      const draft = ModelStore.from(structuredClone(this.store.toData()));
      applyReview(draft, plan);
      await this.fs.stage(async target => {
        await flush(target, ROOT, draft);
        this.history.record(this.history.step(this.viewState()), this.store, () => applyReview(this.store, plan));
      });
      this.store.clearChanges();
      this.refresh();
      this.markDirty();
    });
    this.chain = task.catch(() => undefined);
    return task;
  };

  private get shell(): ArchiShell | null {
    return this.renderRoot.querySelector('archi-shell') as ArchiShell | null;
  }

  private viewState(): ViewState {
    return { members: this.members, bends: this.shell?.bends ?? {} };
  }

  /** The user is about to bend a connection. */
  private onBendsChanging(): void {
    this.history.step(this.viewState());
    this.markDirty();
  }

  /** Undo or redo a step, after whatever edit is still being applied. */
  private travel(direction: 'undo' | 'redo'): void {
    this.chain = this.chain.then(async () => {
      if (!this.fs) return;
      try {
        const view = direction === 'undo'
          ? this.history.undo(this.store, this.viewState())
          : this.history.redo(this.store);
        if (!view) return;
        await flush(this.fs, ROOT, this.store);
        this.members = view.members;
        if (this.shell) this.shell.bends = view.bends;
        this.error = null;
        this.refresh();
        this.markDirty();
      } catch (e) {
        if (e instanceof UndoConflict) {
          this.history.clear();
          this.error = t('hosts.ide.undoConflict', { element: e.message });
        } else {
          this.error = t('hosts.ide.applyFailed', { message: message(e) });
        }
      }
    });
  }

  /**
   * The shell changed the view — which elements it shows and where. The view is the document's
   * data, so this only touches the in-memory buffer; nothing hits disk until save().
   */
  private onViewChanged(event: CustomEvent): void {
    this.history.step(this.viewState(), event.detail.mergeKey);
    this.members = (event.detail.view.members as ViewMember[]).map((m) => ({ ...m }));
    this.markDirty();
  }

  /** Unsaved work lives in memory (store buffer + this view) until save(). */
  private dirty = false;
  private editVersion = 0;
  private autosaveTimer: number | undefined;

  private markDirty(): void {
    this.editVersion++;
    if (!this.dirty) {
      this.dirty = true;
      const bridge = hostBridge();
      if (bridge) void bridge({ op: 'setModified', modified: true });
    }
    window.clearTimeout(this.autosaveTimer);
    this.autosaveTimer = window.setTimeout(() => void this.save(), 1500);
  }

  /**
   * Apply and buffer — do NOT touch disk. A failed command changes nothing: applyAll rolls the
   * store back atomically, so the in-memory buffer of earlier (unsaved) work is preserved.
   */
  private async run(command: unknown, step: Step<ViewState>): Promise<void> {
    if (!this.fs) return;
    try {
      this.history.record(step, this.store, () => applyAll(this.store, [command as never]));
      await flush(this.fs, ROOT, this.store); // queues the writes; commit happens on save()
      this.error = null;
      this.refresh();
      this.markDirty();
    } catch (e) {
      this.error = e instanceof CommandError ? e.message : t('hosts.ide.applyFailed', { message: message(e) });
    }
  }

  /**
   * Save to disk: the buffered catalog writes plus the view document (members + geometry), flushed
   * as one batch. Fired by the debounce, by Ctrl+S, and by the close safety net. Files only — git
   * is left to the user.
   */
  private async save(asked = false): Promise<void> {
    window.clearTimeout(this.autosaveTimer);
    const bridge = hostBridge();
    if (!bridge) return;
    this.chain = this.chain.then(async () => {
      if (!this.fs || (!this.dirty && !asked)) return;
      if (this.clashes.length) {
        void bridge({ op: 'setModified', modified: true, conflict: true });
        return;
      }
      if (this.dirty) {
        try {
          if (await this.diskMoved(bridge) && !await this.takeDisk()) return;
        } catch (e) {
          this.error = t('hosts.ide.saveFailed', { message: message(e) });
          return;
        }
        await this.saveFiles(this.fs, bridge);
      }
      if (!this.dirty) await this.saveImage(bridge);
    });
    await this.chain;
  }

  /** The view as its file has to say it. */
  private currentDoc(): ViewDoc {
    const nodes: ViewLayout['nodes'] = {};
    const sizes: NonNullable<ViewLayout['sizes']> = {};
    const fills: Record<string, string> = {};
    const expanded = this.members.filter((m) => m.open).map((m) => m.id);
    for (const m of this.members) {
      nodes[m.id] = { x: m.x, y: m.y };
      sizes[m.id] = { w: m.w, h: m.h };
      if (m.fill) fills[m.id] = m.fill;
    }
    return {
      viewId: this.doc.viewId,
      ...(this.doc.name ? { name: this.doc.name } : {}),
      memberIds: this.members.map((m) => m.id),
      geometry: {
        nodes, edges: this.shell?.bends ?? this.initialBends, sizes,
        ...(Object.keys(fills).length ? { fills } : {}),
        ...(expanded.length ? { expanded } : {}),
      },
    };
  }

  private async saveFiles(fs: IdeFileSystem, bridge: Bridge): Promise<void> {
    try {
      const version = this.editVersion;
      this.doc = this.currentDoc();
      const saved = this.store.toData();
      await writeView(bridge, stringify(this.doc));
      this.viewBase = structuredClone(this.doc);
      await fs.commit();
      this.base = saved;
      if (version !== this.editVersion) return; // more layout edits arrived during the write
      this.dirty = false;
      void bridge({ op: 'setModified', modified: false, conflict: false });
    } catch (e) {
      this.error = t('hosts.ide.saveFailed', { message: message(e) });
    }
  }

  /**
   * The image of a view some HLA tells, for its document. Views nobody tells have none: it would be one more
   * file in every commit. Saving with nothing to save writes it too: that is how a view drawn before gets it.
   */
  private async saveImage(bridge: Bridge): Promise<void> {
    try {
      const told = this.store.all('hlas').flatMap((h) => (h.views as { view?: string }[] | undefined) ?? []);
      if (!told.length) return;
      const file = await viewFile(bridge);
      if (!told.some((v) => v.view === file)) return;
      await this.updateComplete; // the shell gets the model it has to draw
      await this.shell?.updateComplete;
      const names = new Map(this.store.types().flatMap((type) => this.store.all(type)).map((e) => [e.id, e.name]));
      const image = await this.shell?.image(Object.fromEntries(
        this.members.filter((m) => names.has(m.id)).map((m) => [m.id, String(names.get(m.id) ?? '')])));
      if (image) await writeViewImage(bridge, image);
    } catch (e) {
      this.error = t('hosts.ide.imageFailed', { message: message(e) });
    }
  }

  /** The view as a page anybody can open: what is on the canvas now, saved or not. */
  private async exportPage(): Promise<void> {
    const bridge = hostBridge();
    if (!bridge) return;
    try {
      const file = (await viewFile(bridge)).split('/').pop()!.replace(/\.modux-view\.yaml$/, '');
      const page = await this.shell?.page(this.doc.name || file);
      if (page) await writeViewPage(bridge, page);
      this.error = null;
    } catch (e) {
      this.error = t('hosts.ide.pageFailed', { message: message(e) });
    }
  }

  /** Another view opens from what is on disk: this one is saved first. */
  private async openView(path: string): Promise<void> {
    const bridge = hostBridge();
    if (!bridge) return;
    await this.chain;
    await this.save();
    if (this.dirty) return; // it could not be saved, and the banner says why
    await bridge({ op: 'openView', path });
  }

  /** The view of a level, which nobody had yet: a document like any other, with something already in it. */
  private async createView({ viewId, name, members }: { viewId: string; name: string; members: ViewMember[] }): Promise<void> {
    const bridge = hostBridge();
    if (!bridge) return;
    await this.chain;
    await this.save();
    if (this.dirty) return;
    const nodes = Object.fromEntries(members.map((m) => [m.id, { x: m.x, y: m.y }])), sizes = Object.fromEntries(members.map((m) => [m.id, { w: m.w, h: m.h }]));
    const memberIds = members.map((m) => m.id);
    try {
      await bridge({ op: 'createView', viewId, name, memberIds, content: stringify({ viewId, name, memberIds, geometry: { nodes, edges: {}, sizes } }) });
    } catch (e) { this.error = message(e); }
  }

  /** How much of the bottom the matrix takes: the drawing stays above it. */
  @state() private docked = 0;
  private readonly dockSize = new ResizeObserver(([entry]) => { this.docked = Math.ceil((entry.target as HTMLElement).offsetHeight); });
  private dock: Element | null = null;
  protected override updated(): void {
    const dock = this.renderRoot.querySelector('modux-matrix');
    if (dock === this.dock) return;
    if (this.dock) this.dockSize.unobserve(this.dock);
    this.dock = dock;
    if (dock) this.dockSize.observe(dock); else this.docked = 0;
  }

  private readonly loadViews = async () => { const bridge = hostBridge(); return bridge ? listViews(bridge) : []; };

  /** What changed since the last release, or the release of a version: Maven's work, in the Run window. It answers in `__moduxChanges`. */
  private async askChanges(release?: string): Promise<void> {
    const bridge = hostBridge();
    if (!bridge) return;
    await this.chain;
    await this.save();
    if (this.dirty) return;
    this.changes = null;
    this.matrix = this.timeline = false; this.workshop = undefined;
    try {
      await bridge({ op: 'changes', ...runRequest(this.store), ...(release ? { release } : {}) });
      this.error = null;
    } catch (e) {
      this.changes = undefined;
      this.error = message(e);
    }
  }

  /** Run only against the reviewed snapshot. A failed save must not start a build of old files. */
  private async verifyEvolution({ level, revision, launched }: { level: string; revision: string; launched: () => void }) {
    this.error = null;
    try {
      const bridge = hostBridge();
      if (!bridge || !['LOCAL', 'COORDINATED', 'CRITICAL'].includes(level)) throw Error('Verification unavailable.');
      await this.chain;
      if (this.clashes.length || this.reloadFailure || revision !== JSON.stringify(this.store.toData()))
        throw Error('Catalog changed. Review it again before verification.');
      await this.save(true);
      if (this.dirty || this.clashes.length || this.reloadFailure || this.fs?.pending() || revision !== JSON.stringify(this.store.toData()))
        throw Error(this.error || 'Catalog not saved. Verification stopped.');
      await bridge({ op: 'evolve', level });
      launched();
    } catch (e) { this.error = message(e); }
  }

  /** What is wrong in the model: `modux:validate`'s work, in the Run window. It answers in `__moduxFindings`. */
  private async askCheck(): Promise<void> {
    const bridge = hostBridge();
    if (!bridge) return;
    await this.chain;
    await this.save();
    if (this.dirty) return;
    this.findings = null;
    this.matrix = false;
    try {
      await bridge({ op: 'check' });
      this.error = null;
    } catch (e) {
      this.findings = undefined;
      this.error = message(e);
    }
  }

  private readonly canFix = (f: FieldFix) => {
    const model = this.store.get('models', f.modelId);
    return !!model && !((model.fields as { name?: string }[] | undefined) ?? []).some((x) => x.name === f.field);
  };

  /** One more edit: it can be undone, and it is saved as any other. */
  private fixFinding(f: FieldFix): void {
    this.onCommand(new CustomEvent('modux-command', { detail: { command: {
      kind: 'add-model-field', modelId: f.modelId, fieldId: `f-${f.field}-${Date.now().toString(36)}`, name: f.field, type: f.type } } }));
  }

  private declareInStep({ useCaseId, stepId, field, id }: Declaration): void {
    const step = (this.store.get('useCases', useCaseId)?.steps as Record<string, unknown>[] | undefined)?.find((x) => x.id === stepId);
    const said = (step?.[field] as string[] | undefined) ?? [];
    if (!step || said.includes(id)) return;
    this.onCommand(new CustomEvent('modux-command', { detail: { command: {
      kind: 'set-element-field', type: 'useCases', id: useCaseId, path: ['steps', stepId, field], value: [...said, id] } } }));
  }

  /** The record goes next to the model, in the same commit as the change. */
  private async acceptChanges({ name, ...record }: Acceptance): Promise<void> {
    try {
      await hostBridge()?.({ op: 'flush', writes: [{ path: `changes/${name}.yaml`, content: stringify(record) }], deletes: [] });
      await this.askChanges();
    } catch (e) { this.error = message(e); }
  }

  /** ▶: what runs is what is on disk, so save first; the IDE asks where and does the rest. */
  /** The classes of an element: the IDE finds them by the names in the files, so those go first. */
  private async openCode(element: { type: string; id: string }): Promise<void> {
    const bridge = hostBridge();
    if (!bridge) return;
    await this.chain;
    await this.save();
    if (this.dirty) return; // it could not be saved, and the banner says why
    try {
      await bridge({ op: 'openCode', ...element });
      this.error = null;
    } catch (e) {
      this.error = message(e);
    }
  }

  private async onRun(): Promise<void> {
    const bridge = hostBridge();
    if (!bridge) return;
    await this.chain;
    await this.save();
    if (this.dirty) return; // it could not be saved, and the banner says why
    try {
      await bridge({ op: 'run', ...runRequest(this.store) });
      this.error = null;
    } catch (e) {
      this.error = message(e);
    }
  }

  override disconnectedCallback(): void {
    window.clearTimeout(this.autosaveTimer);
    if (this.dirty) void this.save();
    for (const type of FOCUS_MOVES) document.removeEventListener(type, this.onFocusMove, true);
    const w = window as unknown as {
      __moduxSave?: unknown; __moduxUndo?: unknown; __moduxRedo?: unknown; __moduxCopy?: unknown;
      __moduxPaste?: unknown; __moduxReload?: unknown;
    };
    if (w.__moduxSave === this.boundSave) {
      delete w.__moduxSave;
      delete w.__moduxUndo;
      delete w.__moduxRedo;
      delete w.__moduxCopy;
      delete w.__moduxPaste;
      delete w.__moduxReload;
      delete (window as { __moduxShow?: unknown }).__moduxShow;
    }
    super.disconnectedCallback();
  }

  /** Stable reference so the IDE host can call save() and disconnect can clear exactly it. */
  private readonly boundSave = () => this.save(true);

  /** Last text-focus state reported to the host, to avoid chattering the bridge on every focus move. */
  private textFocused = false;
  /**
   * Report whether the deep focus is on an editable field (input/textarea/contenteditable), piercing
   * shadow roots. The plugin reads this to decide whether Cmd/Ctrl+C·V is a text edit (leave native)
   * or a canvas clipboard action (route to the shell).
   */
  private readonly onFocusMove = () => { setTimeout(this.reportFocus); };
  private readonly reportFocus = () => {
    const path = (document as unknown as { activeElement: Element | null });
    let el: Element | null = path.activeElement;
    // Walk into shadow roots to the real focus.
    while (el && (el as HTMLElement & { shadowRoot?: ShadowRoot | null }).shadowRoot?.activeElement) {
      el = (el as HTMLElement & { shadowRoot: ShadowRoot }).shadowRoot.activeElement;
    }
    const tag = el?.tagName;
    const editable = tag === 'INPUT' || tag === 'TEXTAREA' || (el as HTMLElement | null)?.isContentEditable === true;
    if (editable === this.textFocused) return;
    this.textFocused = editable;
    const bridge = hostBridge();
    if (bridge) void bridge({ op: 'setTextFocus', value: editable });
  };

  override render() {
    if (!this.model) {
      return html`<div class="banner">${this.error ?? t('hosts.loadingModel')}</div>`;
    }
    return html`
      ${this.reloadFailure ? html`<div class="banner" role="alert">${t('hosts.ide.reloadFailed', { message: this.reloadFailure })}
        <button @click=${() => this.reloadFromDisk()}>${t('hosts.ide.retry')}</button></div>` : nothing}
      ${this.clashes.length ? html`<div class="banner" role="alert">
        ${t('hosts.ide.clash')}
        <ul>${this.clashes.map((c) => {
          const { where, mine, theirs } = describeClash(c, { removed: t('hosts.ide.clashRemoved'), changed: t('hosts.ide.clashChanged') });
          return html`<li><b>${where}</b>${c.order ? ` (${t('hosts.ide.clashOrder')})` : ''}: ${t('hosts.ide.clashSides', { mine, theirs })}</li>`;
        })}</ul>
        <button @click=${() => this.choose('mine')}>${t('hosts.ide.keepMine')}</button>
        <button @click=${() => this.choose('theirs')}>${t('hosts.ide.keepTheirs')}</button>
      </div>` : nothing}
      ${this.error ? html`<div class="banner" role="alert">${this.error}</div>` : nothing}
      <modux-evolve @verify-requested=${(e: CustomEvent) => this.verifyEvolution(e.detail)}
        @check-requested=${() => this.askCheck()} .store=${this.store} .commit=${this.commitReview}></modux-evolve>
      <modux-design-review .store=${this.store} .commit=${this.commitReview}></modux-design-review>
      <archi-shell
        @evolve-requested=${(e: CustomEvent<string>) => this.renderRoot.querySelector<Evolve>('modux-evolve')?.open(e.detail)}
        @design-requested=${() => this.renderRoot.querySelector<DesignReview>('modux-design-review')?.open()}
        .model=${this.model}
        .store=${this.store}
        .view=${{ members: this.members }}
        .viewId=${this.doc.viewId}
        .bends=${this.initialBends}
        .viewName=${this.doc.name}
        .docked=${this.matrix}
        style=${this.docked ? `height: calc(100% - ${this.docked}px)` : ''}
        @modux-command=${this.onCommand}
        @view-changed=${this.onViewChanged}
        @bends-changing=${this.onBendsChanging}
        @history-undo=${() => this.travel('undo')}
        @history-redo=${() => this.travel('redo')}
        .runnable=${true}
        .loadViews=${this.loadViews}
        .createView=${async (name: string) => {
          const bridge = hostBridge();
          if (!bridge) throw new Error(t('hosts.ide.noBridge'));
          await bridge({ op: 'createView', viewId: crypto.randomUUID(), name, memberIds: [] });
        }}
        @view-chosen=${(e: CustomEvent<{ path: string }>) => void this.openView(e.detail.path)}
        @view-wanted=${(e: CustomEvent<{ viewId: string; name: string; members: ViewMember[] }>) => void this.createView(e.detail)}
        @page-requested=${() => void this.exportPage()}
        @run-requested=${this.onRun}
        @code-requested=${(e: CustomEvent<{ type: string; id: string }>) => void this.openCode(e.detail)}
        @changes-requested=${() => this.askChanges()}
        @check-requested=${() => { this.timeline = false; this.workshop = undefined; void this.askCheck(); }}
        @matrix-requested=${() => { this.matrix = !this.matrix; this.timeline = false; this.workshop = undefined; this.findings = this.changes = undefined; }}
        @timeline-requested=${() => { this.timeline = !this.timeline; this.matrix = false; this.workshop = undefined; this.findings = this.changes = undefined; }}
        @workshop-chosen=${(e: CustomEvent<string>) => { this.workshop = e.detail; this.matrix = this.timeline = false; this.findings = this.changes = undefined; }}
      ></archi-shell>
      ${this.matrix ? html`<modux-matrix .store=${this.store} .version=${this.model}
        @matrix-closed=${() => (this.matrix = false)}
        @matrix-chosen=${(e: CustomEvent<string>) => this.shell?.hostShow(e.detail)}></modux-matrix>` : nothing}
      ${this.timeline ? html`<modux-timeline .store=${this.store} .version=${this.model} .report=${this.findings}
        @timeline-closed=${() => { this.timeline = false; this.findings = undefined; }}
        @timeline-check=${() => this.askCheck()}
        @timeline-findings=${() => (this.timeline = false)}
        @timeline-chosen=${(e: CustomEvent<string>) => this.shell?.hostShow(e.detail)}></modux-timeline>` : nothing}
      ${this.workshop && this.store.has('workshops', this.workshop) ? html`<modux-workshop .store=${this.store} .version=${this.model} .workshopId=${this.workshop}
        @modux-command=${this.onCommand}
        @workshop-closed=${() => (this.workshop = undefined)}
        @sketches-drawn=${(e: CustomEvent<Conversion[]>) => this.shell?.hostDraw(e.detail.map((c) => ({ id: c.elementId, kind: DRAWN_AS[c.type] ?? (c.policy ? 'policy' : 'usecase') })))}
        @sketch-review=${(e: CustomEvent<string>) => this.shell?.hostReview(e.detail)}
        @sketch-element-chosen=${(e: CustomEvent<string>) => this.shell?.hostShow(e.detail)}></modux-workshop>` : nothing}
      ${this.workshop && this.store.has('stories', this.workshop) ? html`<modux-story .store=${this.store} .version=${this.model} .storyId=${this.workshop}
        @modux-command=${this.onCommand}
        @workshop-closed=${() => (this.workshop = undefined)}
        @sketches-drawn=${(e: CustomEvent<Conversion[]>) => this.shell?.hostDraw(e.detail.map((c) => ({ id: c.elementId, kind: DRAWN_AS[c.type] ?? (c.policy ? 'policy' : 'usecase') })))}
        @sketch-review=${(e: CustomEvent<string>) => this.shell?.hostReview(e.detail)}
        @sketch-element-chosen=${(e: CustomEvent<string>) => this.shell?.hostShow(e.detail)}></modux-story>` : nothing}
      ${this.findings === undefined || this.timeline ? nothing : html`<modux-findings .report=${this.findings} .canFix=${this.canFix}
        @findings-closed=${() => (this.findings = undefined)}
        @check-requested=${() => this.askCheck()}
        @finding-chosen=${(e: CustomEvent<string>) => this.shell?.hostShow(e.detail)}
        @finding-declared=${(e: CustomEvent<Declaration>) => this.declareInStep(e.detail)}
        @finding-fixed=${(e: CustomEvent<FieldFix>) => this.fixFinding(e.detail)}></modux-findings>`}
      ${this.changes === undefined ? nothing : html`<modux-changes .report=${this.changes}
        @changes-closed=${() => (this.changes = undefined)}
        @changes-accepted=${(e: CustomEvent<Acceptance>) => this.acceptChanges(e.detail)}
        @changes-released=${(e: CustomEvent<string>) => this.askChanges(e.detail)}></modux-changes>`}
    `;
  }
}

const message = (error: unknown) => (error instanceof Error ? error.message : String(error));

/** What was read, by type, for the IDE log. */
const summary = (store: ModelStore) =>
  store.types().map((type) => `${type}=${store.all(type).length}`).join(' ') || 'vacío';

declare global {
  interface HTMLElementTagNameMap {
    'modux-archi-ide': ModuxArchiIde;
  }
}
