/**
 * The model on disk, as the extension needs it. Nothing here knows VS Code, and nothing decides what an
 * element says: the editor does. The rules are those of the IntelliJ plugin (`ModuxProject`, `ViewFiles`,
 * `ModelElements`, `ElementCode`, `ReferencedProjects`), so that both find the same things.
 */
import * as fs from 'node:fs';
import * as os from 'node:os';
import * as path from 'node:path';

export const VIEW_SUFFIX = '.modux-view.yaml';
const PROJECTS = 'projects';

const isDir = (p: string) => fs.statSync(p, { throwIfNoEntry: false })?.isDirectory() === true;
const isFile = (p: string) => fs.statSync(p, { throwIfNoEntry: false })?.isFile() === true;
const entries = (dir: string) => (isDir(dir) ? fs.readdirSync(dir, { withFileTypes: true }) : []);

/** `.modux` by its name; `modux`, a name anything can have, only with a model inside. */
export function isCatalog(dir: string): boolean {
  const name = path.basename(dir);
  return isDir(dir) && (name === '.modux' || (name === 'modux' && isDir(path.join(dir, PROJECTS))));
}

export function catalogIn(dir: string): string | undefined {
  return [path.join(dir, 'modux'), path.join(dir, '.modux')].find(isCatalog);
}

function* upwards(from: string): Generator<string> {
  for (let dir = from; ; dir = path.dirname(dir)) {
    yield dir;
    if (dir === path.dirname(dir)) return;
  }
}

/** The model a file belongs to: the nearest folder above that holds one. */
export function catalogFor(file: string): string | undefined {
  for (const dir of upwards(isDir(file) ? file : path.dirname(file))) {
    const catalog = catalogIn(dir);
    if (catalog) return catalog;
  }
  return undefined;
}

/** The same for generated code, which has a `.modux` of its own without a model. */
export function modelAbove(file: string): string | undefined {
  for (const dir of upwards(isDir(file) ? file : path.dirname(file))) {
    const catalog = catalogIn(dir);
    if (catalog && isDir(path.join(catalog, PROJECTS))) return catalog;
  }
  return undefined;
}

/** A path inside `root`: the page asks with relative ones, and none may leave it. */
function inside(root: string, relative: string): string {
  const resolved = path.resolve(root, ...relative.split('/').filter(Boolean));
  if (resolved !== root && !resolved.startsWith(root + path.sep)) throw new Error(`outside the model: ${relative}`);
  return resolved;
}

export interface Write { path: string; content: string }

export const files = {
  list: (root: string, dir: string) => entries(inside(root, dir)).filter((e) => !isDir(path.join(inside(root, dir), e.name))).map((e) => e.name),
  listDirs: (root: string, dir: string) => entries(inside(root, dir)).filter((e) => isDir(path.join(inside(root, dir), e.name))).map((e) => e.name),
  read: (root: string, file: string) => fs.readFileSync(inside(root, file), 'utf8'),
  exists: (root: string, file: string) => fs.existsSync(inside(root, file)),
  /** Every path is looked at before the first is written. `about` hears what each file is going to say. */
  flush(root: string, writes: Write[], deletes: string[], about: (file: string, content: string | null) => void = () => {}): number {
    const all = [...writes.map((w) => ({ file: inside(root, w.path), content: w.content as string | null })),
      ...deletes.map((d) => ({ file: inside(root, d), content: null }))];
    if (all.some(({ file }) => file === root)) throw new Error('not a file of the model');
    for (const { file, content } of all) {
      about(file, content);
      if (content === null) { fs.rmSync(file, { force: true }); continue; }
      fs.mkdirSync(path.dirname(file), { recursive: true });
      fs.writeFileSync(file, content);
    }
    return all.length;
  },
};

// ── views ──────────────────────────────────────────────────────────────────

const IGNORED = new Set(['node_modules', 'target', 'build', 'generated']);
const ignored = (name: string) => name.startsWith('.') || IGNORED.has(name.toLowerCase());
const viewFolder = (dir: string) => !ignored(path.basename(dir)) && !isCatalog(dir) && !catalogIn(dir);

/** The views beside a model, without what is hidden, generated or of another model. */
export function viewsOf(root: string): string[] {
  const found: string[] = [];
  const visit = (dir: string) => {
    for (const entry of entries(dir)) {
      const at = path.join(dir, entry.name);
      if (entry.isDirectory()) { if (viewFolder(at)) visit(at); }
      else if (entry.isFile() && entry.name.endsWith(VIEW_SUFFIX)) found.push(at);
    }
  };
  visit(root);
  return found.sort();
}

export const slug = (name: string) => name.trim().toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '') || 'view';

export interface NewView { id?: string; members?: string[]; content?: string; openExisting?: boolean }

/** `relative` may have folders; only its last part, the title, becomes a slug. */
export function createView(base: string, relative: string, wanted: NewView = {}): string {
  const parts = relative.trim().split('/');
  parts.forEach((part, i) => {
    if (!part || part !== part.trim() || part.startsWith('.') || part.endsWith('.') || /[\\:*?"<>|\x00-\x1f]/.test(part)
      || (i < parts.length - 1 && ignored(part))) throw new Error('Use a relative view name with / between folders.');
  });
  const title = parts.pop()!;
  const catalog = catalogFor(base), root = catalog ? path.dirname(catalog) : base;
  let dir = base;
  for (const part of parts) dir = path.join(dir, part);
  for (let at = dir; at !== root; at = path.dirname(at)) {
    if (fs.existsSync(at) && (!isDir(at) || !viewFolder(at))) throw new Error('Choose a folder beside the model catalog.');
  }
  const file = path.join(dir, slug(title) + VIEW_SUFFIX);
  if (fs.existsSync(file)) {
    if (wanted.openExisting) return file;
    throw new Error(`View already exists: ${file}`);
  }
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(file, wanted.content?.trim() ? wanted.content
    : `viewId: ${JSON.stringify(wanted.id ?? crypto.randomUUID())}\nname: ${JSON.stringify(title)}\nmemberIds: ${JSON.stringify(wanted.members ?? [])}\ngeometry:\n  nodes: {}\n  edges: {}\n`,
    { flag: 'wx' });
  return file;
}

// ── a new model ────────────────────────────────────────────────────────────

const RESERVED = new Set(('abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float '
  + 'for goto if implements import instanceof int interface long native new package private protected public return short static strictfp super switch '
  + 'synchronized this throw throws transient try void volatile while true false null _').split(' '));

export const validPackage = (name: string) => name.split('.').every((part) => /^[a-zA-Z_][a-zA-Z0-9_]*$/.test(part) && !RESERVED.has(part));

export function defaultPackage(name: string): string {
  const part = slug(name).replaceAll('-', '');
  return `com.example.${validPackage(part) ? part : `app${part}`}`;
}

export interface NewModel { name: string; packageName: string; maven: boolean; format: boolean; version: string }

/** The project, and what Maven needs to check and run it. What is already there is kept. */
export function createModel(dir: string, { name, packageName, maven, format, version }: NewModel): void {
  if (catalogIn(dir)) throw new Error('There is a model here already.');
  if (!name.trim() || !validPackage(packageName)) throw new Error('Invalid name or package');
  const id = slug(name), group = packageName.includes('.') ? packageName.slice(0, packageName.lastIndexOf('.')) : packageName;
  const write = (file: string, content: string) => {
    const at = path.join(dir, file);
    if (fs.existsSync(at)) return;
    fs.mkdirSync(path.dirname(at), { recursive: true });
    fs.writeFileSync(at, content, { flag: 'wx' });
  };
  write(`.modux/projects/${id}.yaml`, `id: ${JSON.stringify(id)}\nname: ${JSON.stringify(name.trim())}\npackageName: ${packageName}\noutputPath: generated\n`);
  if (!maven) return;
  write('pom.xml', `<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>${group}</groupId>
  <artifactId>${id}</artifactId>
  <version>1.0-SNAPSHOT</version>
  <packaging>pom</packaging>
  <build>
    <plugins>
      <plugin>
        <groupId>io.mateu.modux</groupId>
        <artifactId>modux-maven-plugin</artifactId>
        <version>${version}</version>
      </plugin>
    </plugins>
  </build>
</project>
`);
  if (format) write('.mvn/jvm.config', ['api', 'code', 'file', 'main', 'parser', 'tree', 'util']
    .map((module) => `--add-exports=jdk.compiler/com.sun.tools.javac.${module}=ALL-UNNAMED\n`).join(''));
}

// ── elements ───────────────────────────────────────────────────────────────

/** `code` is its name in the code; `type`, its folder in the catalog. */
export interface Element { id: string; name: string; code: string; type: string; file: string }

const NOT_SEARCHED = new Set(['archimateRelations', 'relationships', 'diagrams', 'changes']);

/** The text of a one-line YAML value. */
export function plain(value: string): string {
  if (value.length > 1 && value.startsWith('"') && value.endsWith('"')) return value.slice(1, -1).replaceAll('\\"', '"').replaceAll('\\\\', '\\');
  if (value.length > 1 && value.startsWith("'") && value.endsWith("'")) return value.slice(1, -1).replaceAll("''", "'");
  const text = value.replace(/ #.*$/, '').trimEnd();
  return ['null', '~', '|', '>'].includes(text) ? '' : text;
}

/** The element a file of a catalog holds, when it says what it is called. */
export function elementOf(file: string): Element | undefined {
  const type = path.basename(path.dirname(file));
  if (!/\.ya?ml$/.test(file) || NOT_SEARCHED.has(type) || !isCatalog(path.dirname(path.dirname(file))) || !isFile(file)) return undefined;
  const says: Record<string, string> = {};
  for (const [, field, value] of fs.readFileSync(file, 'utf8').matchAll(/^(id|name|title):[ \t]*(\S.*?)[ \t]*\r?$/gm)) says[field] = plain(value);
  const name = says.title?.trim() ? says.title : says.name;
  return says.id?.trim() && name?.trim() ? { id: says.id, name, code: says.name?.trim() ? says.name : name, type, file } : undefined;
}

export function elementsIn(catalog: string, types?: readonly string[]): Element[] {
  return (types ?? files.listDirs(catalog, '')).flatMap((type) => files.list(catalog, type).flatMap((name) => elementOf(path.join(catalog, type, name)) ?? []));
}

/** What a folder of the catalog holds, for a person: `useCases` is «Use case». */
export function kind(type: string): string {
  const words = type.replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase();
  if (words === 'hlas') return 'HLA';
  const one = words.endsWith('analyses') ? words.replace(/es$/, 'is') : words.endsWith('ies') ? words.replace(/ies$/, 'y')
    : /(ss|x|ch|sh)es$/.test(words) ? words.replace(/es$/, '') : words.replace(/s$/, '');
  const said = one.replace(/\b(api|ui|bff|acl|url|mcp|rag|ai|dns)\b/g, (word) => word.toUpperCase());
  return said[0].toUpperCase() + said.slice(1);
}

const escaped = (text: string) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/** The view to show an element in: one that has it, better if it is open; else any, whose tree lists it. */
export function viewFor(element: Element, open: ReadonlySet<string> = new Set()): string | undefined {
  const views = viewsOf(path.dirname(path.dirname(path.dirname(element.file)))).sort((a, b) => Number(open.has(b)) - Number(open.has(a)));
  const token = new RegExp(`(?<![\\w-])${escaped(element.id)}(?![\\w-])`);
  return views.find((view) => token.test(fs.readFileSync(view, 'utf8'))) ?? views[0];
}

/** The element with this id; or the one that has it inside, as an aggregate has its operations. */
export function holderOf(elements: Element[], id: string): Element | undefined {
  const within = new RegExp(`^[ \\t]+(?:- )?id:[ \\t]*["']?${escaped(id)}["']?[ \\t]*\\r?$`, 'm');
  return elements.find((e) => e.id === id) ?? elements.find((e) => within.test(fs.readFileSync(e.file, 'utf8')));
}

// ── elements and their classes ─────────────────────────────────────────────

/** The elements that become code, the likeliest first: an aggregate and its model share a name. */
export const CODED = ['useCases', 'aggregates', 'workflows', 'sagas', 'processes', 'domainServices', 'readModels', 'projections', 'queryServices',
  'gateways', 'integrationEvents', 'domainEvents', 'applicationEvents', 'scheduledTriggers', 'subscriptions', 'entities', 'valueObjects', 'codeTables',
  'enums', 'pages', 'models', 'uiAdapters', 'boundedContexts'] as const;
const NAMED_AFTER = new Set(['usecases', 'aggregates', 'pages']);
const BUILT = new Set(['target', 'build', 'out', 'node_modules']);

const key = (name: string) => name.toLowerCase().replace(/[^\p{L}\p{Nd}]/gu, '');

/** Whether `name` has `wanted` as whole words: «LoanRow» has «loan», «Loaned» does not. */
export function contains(name: string, wanted: string): boolean {
  const words = name.replace(/[^\p{L}\p{Nd}]/gu, ''), lower = words.toLowerCase();
  for (let at = lower.indexOf(wanted); at >= 0; at = lower.indexOf(wanted, at + 1)) {
    const end = at + wanted.length;
    if ((at === 0 || /\p{Lu}/u.test(words[at])) && (end === words.length || !/\p{Ll}/u.test(words[end]))) return true;
  }
  return false;
}

/** The Java files of a model: not what is compiled, nor what belongs to a model further down. */
function sourcesOf(catalog: string): string[] {
  const found: string[] = [];
  const visit = (dir: string) => {
    const here = entries(dir), project = here.some((e) => e.name === 'pom.xml');
    for (const entry of here) {
      const at = path.join(dir, entry.name);
      if (entry.isFile() && entry.name.endsWith('.java')) found.push(at);
      if (!entry.isDirectory() || entry.name.startsWith('.') || entry.name === 'node_modules' || (project && BUILT.has(entry.name))) continue;
      const other = catalogIn(at);
      if (at !== catalog && !(other && isDir(path.join(other, PROJECTS)))) visit(at);
    }
  };
  visit(path.dirname(catalog));
  return found;
}

/** The folders of a class named after an element, the nearest first. */
function foldersOf(file: string): string[] {
  const parts = path.dirname(file).split(path.sep), at = parts.findLastIndex((part) => NAMED_AFTER.has(part));
  return at < 0 ? [] : parts.slice(at + 1).reverse();
}

function likeliest(fit: Element[]): Element[] {
  const rank = (e: Element) => CODED.indexOf(e.type as (typeof CODED)[number]), first = Math.min(...fit.map(rank));
  return fit.filter((e) => rank(e) === first);
}

function comesFrom(file: string, sources: string[], elements: Element[]): Element[] {
  let folders = foldersOf(file);
  const base = path.basename(file);
  // a hook written by hand is beside the others; what it implements is in the folder of its element
  if (!folders.length && base.startsWith('Default')) {
    const implemented = sources.find((other) => path.basename(other) === base.slice('Default'.length));
    if (implemented) folders = foldersOf(implemented);
  }
  for (const folder of folders) {
    const found = elements.filter((e) => key(e.code) === folder);
    if (found.length) return likeliest(found);
  }
  const fit = elements.filter((e) => key(e.code) && contains(path.basename(file, '.java'), key(e.code)));
  const longest = Math.max(0, ...fit.map((e) => key(e.code).length));
  return likeliest(fit.filter((e) => key(e.code).length === longest));
}

/** The elements a class comes from: none, one, or several that fit equally well. The YAML of one is that one. */
export function elementsOf(file: string): Element[] {
  const own = elementOf(file);
  if (own) return [own];
  const catalog = file.endsWith('.java') ? modelAbove(file) : undefined;
  if (!catalog) return [];
  const sources = path.basename(file).startsWith('Default') ? sourcesOf(catalog) : [];
  return comesFrom(file, sources, elementsIn(catalog, CODED));
}

export const byHand = (file: string) => file.split(path.sep).join('/').includes('-custom/src/');

/** The classes that come from an element: its own first, then what is written by hand, the rest, and the tests. */
export function codeOf(element: Element): string[] {
  const catalog = path.dirname(path.dirname(element.file)), root = path.dirname(catalog);
  const sources = sourcesOf(catalog), elements = elementsIn(catalog, CODED), wanted = key(element.code);
  const rank = (file: string) => {
    const name = key(path.basename(file, '.java'));
    if (file.split(path.sep).join('/').includes('/src/test/')) return 3;
    return name === wanted || name === `${wanted}usecase` ? 0 : byHand(file) ? 1 : 2;
  };
  return sources
    .filter((file) => path.basename(file).startsWith('Default') || key(path.relative(root, file)).includes(wanted))
    .filter((file) => comesFrom(file, sources, elements).some((e) => e.file === element.file))
    .sort((a, b) => rank(a) - rank(b) || path.basename(a).localeCompare(path.basename(b)) || a.localeCompare(b));
}

// ── other projects ─────────────────────────────────────────────────────────

/** Where a referenced model is on this machine: at its path, or beside this repository under its name. */
export function locate(catalog: string, gitUrl?: string, at?: string): string | undefined {
  let candidate: string | undefined;
  if (at?.trim()) candidate = path.resolve(catalog, at.trim().replace(/^~(?=$|[\\/])/, os.homedir()));
  else {
    const name = gitUrl?.trim().replace(/\/+$/, '').replace(/\.git$/, '').split(/[/:]/).pop();
    if (!name || name === '.' || name === '..' || name.includes('\\')) return undefined;
    candidate = path.join(path.dirname(path.dirname(catalog)), name);
  }
  return isCatalog(candidate) ? candidate : catalogIn(candidate);
}

// ── what modux:validate says ───────────────────────────────────────────────

export interface Finding { severity: 'ERROR' | 'WARNING' | 'INFO'; ruleId: string; message: string; elementId?: string; elementName?: string }
export interface Report { findings: Finding[] }

/** The report, or nothing when an older plugin wrote something else. */
export function readReport(json: string): Report | undefined {
  try {
    const report = JSON.parse(json) as Report | null;
    const list = (value: unknown) => value === undefined || value === null || Array.isArray(value);
    const fine = Array.isArray(report?.findings) && (report.findings as unknown as Record<string, unknown>[]).every((f) => !!f
      && ['ERROR', 'WARNING', 'INFO'].includes(f.severity as string) && typeof f.message === 'string' && typeof f.ruleId === 'string' && list(f.declares) && list(f.fixes));
    return fine ? report! : undefined;
  } catch { return undefined; }
}

export interface Problem { file: string; text: string; rule: string; error: boolean }

/** What goes to the Problems panel, each on the file of its element; what has none, on the project's. */
export function problemsOf(catalog: string, report: Report): Problem[] {
  const elements = elementsIn(catalog), project = elements.find((e) => e.type === PROJECTS)?.file ?? path.join(catalog, PROJECTS);
  const seen = new Set<string>();
  return report.findings.filter((f) => f.severity !== 'INFO').flatMap((f) => {
    const element = f.elementId ? holderOf(elements, f.elementId) : undefined;
    const name = f.elementName && f.elementName !== f.elementId ? f.elementName : element?.id === f.elementId ? element?.name : f.elementId;
    const problem = { file: element?.file ?? project, text: `${name ? `${name}: ` : ''}${f.message}`, rule: f.ruleId, error: f.severity === 'ERROR' };
    const same = JSON.stringify(problem);
    if (seen.has(same)) return [];
    seen.add(same);
    return [problem];
  });
}
