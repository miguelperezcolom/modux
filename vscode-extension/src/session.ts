/** One view open in the editor: answers what the page asks, as `EditorBridge` does in IntelliJ. */
import * as fs from 'node:fs';
import { canEvolve, level, type Level } from './maven.ts';
import * as path from 'node:path';
import { catalogFor, createView, elementsIn, files, locate, viewsOf, CODED, VIEW_SUFFIX, type Element, type Write } from './model.ts';

export interface Environment { name: string; context?: string; namespace?: string }
export interface RunRequest { outputPath?: string; environments?: Environment[]; release?: string }

/** What only the IDE can do. */
export interface Ide {
  modified(modified: boolean, conflict: boolean): void;
  openView(file: string): void;
  openCode(element: Element): void;
  /** In the browser. */
  openPage(file: string): void;
  run(catalog: string, request: RunRequest): void;
  trustedRoot(catalog: string): string | undefined;
  evolve(catalog: string, risk: Level): void;
  /** They answer later, in the page. */
  check(catalog: string): void;
  changes(catalog: string, request: RunRequest): void;
}

type Request = { op: string } & Record<string, unknown>;

export class Session {
  readonly view: string;
  readonly catalog: string | undefined;
  private readonly ide: Ide;
  /** What this view wrote last in each file, to tell its own writes from everybody else's. */
  private readonly written = new Map<string, string | null>();
  /** The other projects the page was told about: the only ones it can read. */
  private readonly references = new Set<string>();
  private toShow: string | null = null;
  private isReady = false;

  constructor(view: string, ide: Ide) {
    this.view = view;
    this.catalog = catalogFor(view);
    this.ide = ide;
  }

  private get root(): string { return path.dirname(this.catalog ?? this.view); }

  private get model(): string {
    if (!this.catalog) throw new Error('There is no modux/ (or .modux/) model above this view');
    return this.catalog;
  }

  /** Another project is only read: nothing that writes looks at `root`. */
  private readable({ root }: Request): string {
    if (typeof root !== 'string' || !root) return this.model;
    if (!this.references.has(root)) throw new Error(`no such project root: ${root}`);
    return root;
  }

  /** The element to show, now or when the page has its model. Returns whether the page can be told already. */
  show(id: string): boolean {
    if (!this.isReady) this.toShow = id;
    return this.isReady;
  }

  /** The page is loaded again: it asks for everything once more. */
  restart(): void { this.isReady = false; }

  /** Whether a change on disk is somebody else's. */
  foreign(file: string): boolean {
    if (!this.written.has(file)) return true;
    let now: string | null = null;
    try { now = fs.readFileSync(file, 'utf8'); } catch { /* it is gone */ }
    if (now === this.written.get(file)) return false;
    this.written.delete(file); // from here on it is theirs, even if it says again what we wrote
    return true;
  }

  handle(request: Request): unknown {
    const text = (field: string) => (typeof request[field] === 'string' ? (request[field] as string) : undefined);
    const at = () => { const p = text('path'); if (p === undefined) throw new Error('path missing'); return p; };
    switch (request.op) {
      case 'list': return files.list(this.readable(request), at());
      case 'listDirs': return files.listDirs(this.readable(request), at());
      case 'read': return files.read(this.readable(request), at());
      case 'exists': return files.exists(this.readable(request), at());
      case 'flush': return files.flush(this.model, request.writes as Write[], request.deletes as string[], (file, content) => this.written.set(file, content));
      case 'readView': return fs.readFileSync(this.view, 'utf8');
      case 'writeView': fs.writeFileSync(this.view, text('content') ?? ''); return true;
      case 'viewFile': return path.relative(this.root, this.view).split(path.sep).join('/');
      case 'writeViewImage': {
        const image = this.view.replace(/\.yaml$/, '.svg'), content = text('content') ?? '';
        if (!fs.existsSync(image) || fs.readFileSync(image, 'utf8') !== content) fs.writeFileSync(image, content);
        return true;
      }
      case 'writeViewPage': {
        const page = this.view.replace(/\.yaml$/, '.html');
        fs.writeFileSync(page, text('content') ?? '');
        this.ide.openPage(page);
        return true;
      }
      case 'createView': {
        const id = text('viewId')!, name = text('name')?.trim();
        const created = createView(this.root, `views/${name || id}`, { id, members: (request.memberIds as string[] | undefined) ?? [], content: text('content'), openExisting: true });
        this.ide.openView(created);
        return created;
      }
      case 'listViews': return viewsOf(this.root).map((file) => ({ path: file, file: path.relative(this.root, file).split(path.sep).join('/'), content: fs.readFileSync(file, 'utf8') }));
      case 'openView': {
        if (!at().endsWith(VIEW_SUFFIX) || !viewsOf(this.root).includes(at())) throw new Error(`not a view of this project: ${at()}`);
        this.ide.openView(at());
        return null;
      }
      case 'resolveProject': {
        const located = this.catalog && locate(this.catalog, text('gitUrl'), text('path'));
        if (located) this.references.add(located);
        return located ?? null;
      }
      case 'setModified': this.ide.modified(request.modified === true, request.conflict === true); return null;
      case 'setTextFocus': return null; // the keys of a text field reach it by themselves here
      case 'run': this.ide.run(this.model, request as RunRequest); return null;
      case 'changes': this.ide.changes(this.model, request as RunRequest); return null;
      case 'canEvolve': return !!this.catalog && canEvolve(this.catalog, this.ide.trustedRoot(this.catalog));
      case 'evolve': {
        if (Object.keys(request).length !== 2) throw new Error('Expected only the Evolve risk level');
        const risk = level(request.level);
        if (!canEvolve(this.model, this.ide.trustedRoot(this.model))) throw new Error('Evolve needs a model and pom.xml in a trusted workspace');
        this.ide.evolve(this.model, risk);
        return null;
      }
      case 'check': this.ide.check(this.model); return null;
      case 'ready': {
        const id = this.toShow;
        this.isReady = true;
        this.toShow = null;
        return id;
      }
      case 'openCode': {
        const type = text('type'), id = text('id');
        const element = (CODED as readonly string[]).includes(type ?? '') ? elementsIn(this.model, [type!]).find((e) => e.id === id) : undefined;
        if (!element) throw new Error(`not an element with code: ${type}/${id}`);
        this.ide.openCode(element);
        return null;
      }
      default: throw new Error(`unknown op: ${request.op}`);
    }
  }
}
