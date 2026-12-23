/** The editor driven like a person does: what is on the screen, with the mouse and the keyboard. */
import { mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium, type Browser, type Page } from 'playwright-core';
import { createServer, type ViteDevServer } from 'vite';
import { expect } from 'vitest';
import { parse } from 'yaml';
import { fieldsOf, rootDef, type DefName, type Field } from '../src/store/schema.js';
import { normalize } from '../src/store/store.js';

export type Piece = Record<string, unknown>;
export type System = Record<string, Piece[]>;
/** What things say goes before what they refer to: a reference needs something to be chosen from. */
type Pass = 'content' | 'references' | 'both';

const HERE = dirname(fileURLToPath(import.meta.url));
export const SAMPLES = join(HERE, '../../sample');

export class Browsing {
  private constructor(private readonly server: ViteDevServer, private readonly browser: Browser) {}
  /** The installed Chrome, or the browser in CHROME. */
  static async start(): Promise<Browsing> {
    const server = await createServer({ root: join(HERE, '..'), server: { port: 0 }, logLevel: 'error' });
    await server.listen();
    return new Browsing(server, await chromium.launch(process.env.CHROME ? { executablePath: process.env.CHROME } : { channel: 'chrome' }));
  }
  async stop() { await this.browser.close(); await this.server.close(); }
  async open(viewport: { width: number; height: number }): Promise<Editor> {
    const page = await this.browser.newPage({ viewport, locale: 'en' });
    page.setDefaultTimeout(5000);
    const editor = new Editor(page);
    await page.goto(`${this.server.resolvedUrls!.local[0]}archi-plugin-harness.html`, { timeout: 60_000 }); // the first load compiles the editor
    await page.locator('archi-shell .palette').waitFor();
    return editor;
  }
}

/** A model: a folder with one file per element, or a single file with all of them. */
export function readSystem(dir: string): System {
  if (dir.endsWith('.yaml'))
    return Object.fromEntries(Object.entries(parse(readFileSync(dir, 'utf8')) as Record<string, Piece[]>).map(([type, list]) => [type, list.map(normalize)]));
  const system: System = {};
  for (const type of readdirSync(dir, { withFileTypes: true })) {
    if (!type.isDirectory()) continue;
    system[type.name] = readdirSync(join(dir, type.name)).sort().map((f) => normalize(parse(readFileSync(join(dir, type.name, f), 'utf8')) as Piece));
  }
  return system;
}

const callOf = (x: Piece) => x.name ?? x.label ?? x.title;

export class Editor {
  readonly errors: string[] = [];
  /** What each element and piece of the original is called here: the editor gives its own ids. */
  readonly ids = new Map<string, string>();
  /** How many values were written in the panel, and which: what a drawing does not say. */
  written: string[] = [];
  /** What the panel had to say that is not a text or a number: pieces and lines a drawing should give. */
  structure(): Record<string, number> {
    const count: Record<string, number> = {};
    for (const w of this.written) if (/^[+\-^→] /.test(w)) count[w] = (count[w] ?? 0) + 1;
    return Object.fromEntries(Object.entries(count).sort((a, b) => b[1] - a[1]));
  }

  constructor(readonly page: Page) {
    page.on('pageerror', (e) => this.errors.push(e.message));
    page.on('console', (m) => { if (m.type() === 'error' && !m.location().url.endsWith('/favicon.ico')) this.errors.push(m.text()); });
  }

  // ---- files -----------------------------------------------------------------
  /** Saves, and reads what was saved. */
  async system(): Promise<System> {
    const refused = page(this.page, 'modux-archi-ide .banner');
    expect(await refused.count() ? await refused.textContent() : '', 'the editor refused something').toBe('');
    const system: System = {};
    for (const [path, content] of Object.entries(await this.files())) (system[path.split('/').at(-2)!] ??= []).push(parse(content) as Piece);
    return system;
  }
  private async files(): Promise<Record<string, string>> {
    await this.page.evaluate(() => (window as unknown as { __moduxSave(): Promise<void> }).__moduxSave());
    return this.page.evaluate(() => JSON.parse(localStorage.getItem('archi-harness-catalog') ?? '{}') as Record<string, string>);
  }
  view(): Promise<{ memberIds: string[] }> {
    return this.page.evaluate(() => localStorage.getItem('archi-harness-view')!).then((text) => parse(text) as { memberIds: string[] });
  }
  /** Leaves the model and the view in `e2e/.out/<name>`, to generate from or to look at. */
  async leave(name: string) {
    const out = join(HERE, '.out', name);
    rmSync(out, { recursive: true, force: true });
    for (const [path, content] of Object.entries(await this.files())) {
      const file = join(out, path.startsWith('.modux') ? path : join('.modux', path));
      mkdirSync(dirname(file), { recursive: true });
      writeFileSync(file, content);
    }
    writeFileSync(join(out, `${name}.modux-view.yaml`), await this.page.evaluate(() => localStorage.getItem('archi-harness-view') ?? ''));
    await this.page.screenshot({ path: join(out, 'screen.png') });
  }

  // ---- the catalog and the panel -----------------------------------------------
  private selected = () => this.page.locator('modux-all-fields .head code');
  /** Selects an element in the catalog and shows all its fields. */
  async show(id: string) {
    await this.page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
    await this.page.locator('archi-shell .props .tabs button', { hasText: 'All fields' }).click();
    await expect.poll(() => this.selected().textContent()).toBe(id);
  }
  /** A new element of any type, from the catalog. */
  async create(type: string): Promise<string> {
    const before = await this.selected().count() ? await this.selected().textContent() : '';
    await this.page.locator('select.newany').selectOption(type);
    await expect.poll(async () => (await this.selected().count()) && await this.selected().textContent()).not.toBe(before || 0);
    return (await this.selected().textContent())!;
  }
  private field = (path: string) => this.page.locator(`modux-all-fields [data-field="${path}"]`);
  private async unfold(path: string) {
    const button = this.page.locator(`modux-all-fields [data-piece="${path}"] > .bar > .twist`);
    if (await button.getAttribute('aria-expanded') !== 'true') await button.click();
  }
  private async write(f: Field, value: unknown, path: string) {
    const at = this.field(path);
    const area = async (text: string) => { await at.locator('textarea').fill(text); await at.locator('textarea').blur(); };
    switch (f.kind) {
      case 'bool': return at.locator('input').setChecked(value as boolean);
      case 'enum': return void await at.locator('select').selectOption(value as string);
      case 'texts': return area((value as string[]).join('\n'));
      case 'grid': return area((value as string[][]).map((r) => r.join(' | ')).join('\n'));
      case 'map': return area(Object.entries(value as Record<string, string>).map(([k, v]) => `${k}=${v}`).join('\n'));
      default: {
        const box = at.locator('input, textarea, select');
        if (await box.evaluate((e) => e.tagName) === 'SELECT') await box.selectOption(String(value));
        else { await box.fill(String(value)); await box.blur(); }
      }
    }
  }

  /**
   * Makes the model say what `want` says, through the panel and only where it does not already.
   * Elements are matched by type and name.
   */
  async complete(want: System) {
    const all = Object.entries(want).flatMap(([type, list]) => list.map((e) => ({ type, e })));
    let have = await this.system();
    const here = (type: string, e: Piece) => have[type]?.find((x) => x.id === this.ids.get(e.id as string));
    for (const { type, e } of all) {
      const twin = e.name === undefined ? undefined : have[type]?.find((x) => x.name === e.name);
      if (twin) this.ids.set(e.id as string, twin.id as string);
    }
    for (const { type, e } of all) {
      const twin = here(type, e);
      if (twin) await this.show(twin.id as string);
      else { this.ids.set(e.id as string, await this.create(type)); this.written.push(`+ ${type}`); }
      await this.piece(rootDef(type)!, e, twin ?? {}, '', 'content');
    }
    have = await this.system();
    for (const { type, e } of all) {
      await this.show(this.ids.get(e.id as string)!);
      const made = here(type, e);
      expect(made, `${type} ${String(e.name ?? e.id)} is not in what was written: ${have[type]?.map((x) => x.id)}`).toBeDefined();
      await this.piece(rootDef(type)!, e, made!, '', 'references');
    }
  }

  private async piece(def: DefName, want: Piece, have: Piece, path: string, pass: Pass) {
    for (const f of fieldsOf(def)) {
      const v = want[f.name], now = have[f.name], at = path ? `${path}/${f.name}` : f.name;
      // the editor gives the ids; the one of a value of an enumeration comes from its name
      if (v === undefined || f.name === 'id') continue;
      if (f.kind === 'ref' || f.kind === 'refs') {
        if (pass !== 'content') await this.refer(f, def, v, now, at);
      } else if (f.kind === 'object') {
        await this.unfold(at);
        await this.piece(f.of!, v as Piece, (now ?? {}) as Piece, at, pass);
      } else if (f.kind === 'list') await this.items(f, v as Piece[], (now ?? []) as Piece[], at, pass);
      else if (pass !== 'references' && JSON.stringify(v) !== JSON.stringify(now)) {
        this.written.push(`${def}.${f.name}`);
        await this.write(f, v, at);
      }
    }
  }

  private async refer(f: Field, def: DefName, v: unknown, now: unknown, at: string) {
    const target = (id: string) => {
      expect(this.ids.has(id), `${def}.${f.name} refers to ${id}, which the model does not have`).toBe(true);
      return this.ids.get(id)!;
    };
    const wanted = f.kind === 'refs' ? (v as string[]).map(target) : [target(v as string)];
    const present = f.kind === 'refs' ? (now as string[] | undefined) ?? [] : [now as string];
    for (const id of wanted) if (!present.includes(id)) {
      this.written.push(`→ ${def}.${f.name}`);
      await this.field(at).locator('select').selectOption(id);
    }
    // the drawing may have said more: a new service deploys every module nobody deploys
    for (const id of present) if (f.kind === 'refs' && !wanted.includes(id)) {
      const chips = this.field(at).locator('.chip'), left = await chips.count() - 1;
      this.written.push(`- ${def}.${f.name}`);
      await this.field(at).locator(`.chip[data-id="${id}"] button`).click();
      await expect.poll(() => chips.count()).toBe(left);
    }
  }

  private async items(f: Field, want: Piece[], have: Piece[], at: string, pass: Pass) {
    // nothing refers to a piece without an id, and it may be made of references alone: all at once
    const hasId = fieldsOf(f.of!).some((x) => x.name === 'id');
    if (!hasId && pass === 'content') return;
    const children = this.field(at).locator('> .fold');
    const taken = new Set<number>(), order: string[] = [];
    for (const item of want) {
      const free = (is: (x: Piece) => boolean) => have.findIndex((x, i) => !taken.has(i) && is(x));
      let twin = free((x) => callOf(x) === callOf(item));
      // drawn, and called otherwise: the one that points at the same
      const aims = fieldsOf(f.of!).filter((r) => r.kind === 'ref' && item[r.name]);
      if (twin < 0 && aims.length) twin = free((x) => aims.every((r) => x[r.name] === this.ids.get(item[r.name] as string)));
      let i = twin;
      if (twin >= 0) taken.add(twin);
      else {
        // in the second pass, what the first one made is already in the model
        if (hasId) expect(pass, `${f.of}: ${JSON.stringify(item)}`).not.toBe('references');
        i = await children.count();
        this.written.push(`+ ${f.of}`);
        await this.field(at).locator('> .bar > .more').click();
        await expect.poll(() => children.count()).toBe(i + 1);
      }
      const key = (await children.nth(i).getAttribute('data-piece'))!;
      if (typeof item.id === 'string') this.ids.set(item.id, key.slice(at.length + 1));
      await this.unfold(key);
      await this.piece(f.of!, item, twin >= 0 ? have[twin] : {}, key, hasId ? pass : 'both');
      order.push((await children.nth(i).getAttribute('data-piece'))!);
    }
    if (!hasId || pass === 'references') return;
    // and what the drawing said that the original does not
    for (const key of await children.evaluateAll((all) => all.map((x) => x.getAttribute('data-piece')!))) if (!order.includes(key)) {
      const left = await children.count() - 1;
      this.written.push(`- ${f.of}`);
      await this.page.locator(`modux-all-fields [data-piece="${key}"] > .bar .tools button`).last().click();
      await expect.poll(() => children.count()).toBe(left);
    }
    const now = () => children.evaluateAll((all) => all.map((x) => x.getAttribute('data-piece')!));
    for (const [i, key] of order.entries()) for (let at = (await now()).indexOf(key); at > i; at--) {
      this.written.push(`^ ${f.of}`);
      await this.page.locator(`modux-all-fields [data-piece="${key}"] > .bar .tools button`).first().click();
      await expect.poll(async () => (await now()).indexOf(key)).toBe(at - 1);
    }
  }

  // ---- the drawing -------------------------------------------------------------
  private node = (id: string) => this.page.locator(`modux-canvas g[data-node-id="${id}"]`).first();
  private async centre(id: string): Promise<{ x: number; y: number; w: number; h: number }> {
    const b = (await this.node(id).locator('rect, path').first().boundingBox())!;
    return { x: b.x + b.width / 2, y: b.y + b.height / 2, w: b.width, h: b.height };
  }
  private async drag(from: { x: number; y: number }, to: { x: number; y: number }) {
    const { mouse } = this.page;
    await mouse.move(from.x, from.y);
    await mouse.down();
    await mouse.move((from.x + to.x) / 2, (from.y + to.y) / 2, { steps: 4 });
    await mouse.move(to.x, to.y, { steps: 4 });
    await mouse.up();
  }
  /** Makes room: everything else is measured in the units of the drawing, whatever the zoom. */
  async zoomOut(times: number) {
    for (let i = 0; i < times; i++) await this.page.locator('archi-shell .zoombar button').nth(1).click();
    const measure = () => this.page.locator('modux-canvas').evaluate((c) => {
      const scene = (c as unknown as { sceneFromClient(x: number, y: number): { x: number } });
      return 1000 / (scene.sceneFromClient(1000, 0).x - scene.sceneFromClient(0, 0).x);
    });
    // the zoom is animated
    let last = 0;
    await expect.poll(async () => { const now = await measure(); const still = Math.abs(now - last) < 1e-6; last = now; return still; }).toBe(true);
    this.scale = last;
  }
  private scale = 1;
  /** Drags an element from the palette to the canvas and gives it a name. The point: from the centre of `from`, or of the canvas. */
  async drop(tool: string, name: string, dx: number, dy: number, from?: string): Promise<string> {
    await this.nothingSelected();
    const item = this.page.locator('archi-shell .palette .pitem', { has: this.page.locator(`.lbl:text-is("${tool}")`) }).first();
    await item.scrollIntoViewIfNeeded();
    const b = (await item.boundingBox())!, c = from ? await this.centre(from) : await this.canvas();
    await this.drag({ x: b.x + b.width / 2, y: b.y + b.height / 2 }, { x: c.x + dx * this.scale, y: c.y + dy * this.scale });
    await this.page.locator('archi-shell .props .tabs button', { hasText: 'Main' }).click();
    const row = this.page.locator('archi-shell .tree .row.sel[data-id]');
    await row.waitFor();
    const id = (await row.getAttribute('data-id'))!;
    const input = this.page.locator('archi-shell .props .form input').first();
    await input.fill(name);
    await expect.poll(() => row.locator('.lbl').textContent()).toBe(name);
    return id;
  }
  /** Drags an element that already exists from the catalog to the canvas, and names it. The point: from the centre of `from`, or of the canvas. */
  async place(id: string, name: string, dx: number, dy: number, from?: string) {
    await this.nothingSelected();
    const row = this.page.locator(`archi-shell .tree .row[data-id="${id}"]`);
    await row.scrollIntoViewIfNeeded();
    const b = (await row.boundingBox())!, c = from ? await this.centre(from) : await this.canvas();
    await this.drag({ x: b.x + b.width / 2, y: b.y + b.height / 2 }, { x: c.x + dx * this.scale, y: c.y + dy * this.scale });
    await this.node(id).first().waitFor();
    await row.click();
    await this.page.locator('archi-shell .props .tabs button', { hasText: 'Main' }).click();
    await this.page.locator('archi-shell .props .form input').first().fill(name);
    await expect.poll(() => row.locator('.lbl').textContent()).toBe(name);
  }
  private async canvas() {
    const b = (await this.page.locator('modux-canvas').boundingBox())!;
    return { x: b.x + b.width / 2, y: b.y + b.height / 2, left: b.x, top: b.y };
  }
  async nothingSelected() {
    if (!await this.page.locator('archi-shell .props').count()) return;
    const c = await this.canvas();
    await this.page.mouse.click(c.left + 6, c.top + 6);
    await expect.poll(() => this.page.locator('archi-shell .props').count()).toBe(0);
  }
  /** Moves a box, by its title, so that its centre is at this point from the one of the canvas. */
  async move(id: string, dx: number, dy: number) {
    await this.nothingSelected();
    const c = await this.centre(id), o = await this.canvas(), grip = c.h / 2 - 10 * this.scale;
    await this.drag({ x: c.x, y: c.y - grip }, { x: o.x + dx * this.scale, y: o.y + dy * this.scale - grip });
  }
  /** What is on the screen, next to the result. */
  async picture(name: string, asItIs = false) {
    if (!asItIs) await this.nothingSelected();
    mkdirSync(join(HERE, '.out'), { recursive: true });
    await this.page.screenshot({ path: join(HERE, '.out', `${name}.png`) });
  }
  /** Drags the lower right corner of a box. */
  async grow(id: string, dx: number, dy: number) {
    await this.nothingSelected();
    const c = await this.centre(id);
    await this.page.mouse.click(c.x, c.y - c.h / 2 + 10 * this.scale);
    const handles = this.node(id).locator('[data-resize]');
    await handles.first().waitFor();
    const corners = await Promise.all((await handles.all()).map(async (h) => (await h.boundingBox())!));
    const corner = corners.sort((a, b) => b.x + b.y - a.x - a.y)[0];
    const from = { x: corner.x + corner.width / 2, y: corner.y + corner.height / 2 };
    await this.drag(from, { x: from.x + dx * this.scale, y: from.y + dy * this.scale });
  }
  /** Traces a line with the magic connector; `meaning` picks one when there are several. */
  async connect(from: string, to: string, meaning?: string | RegExp) {
    await this.nothingSelected();
    await this.page.locator('archi-shell .toolbar button', { hasText: 'Magic connector' }).click();
    const a = await this.centre(from), b = await this.centre(to);
    // boxes that hold others are grabbed by their title
    await this.drag({ x: a.x, y: a.y - a.h / 2 + 10 * this.scale }, { x: b.x, y: b.y - b.h / 2 + 10 * this.scale });
    // with one meaning there is nothing to choose
    const menu = this.page.locator('archi-shell .menu');
    await this.page.evaluate(() => new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(done))));
    if (meaning && await menu.count()) await menu.locator('.mi', { hasText: meaning }).first().click();
    await expect.poll(async () => (await menu.count() ? await menu.innerText() : ''), { message: 'several meanings and none chosen' }).toBe('');
    const refused = this.page.locator('archi-shell .toast[data-refused]');
    expect(await refused.count() ? await refused.textContent() : '', 'the line was refused').toBe('');
    await this.page.keyboard.press('Escape');
  }

  // ---- comparing ----------------------------------------------------------------
  /** Every element of `want` is in the model, saying the same. Returns what the model has besides. */
  async expectSame(want: System): Promise<string[]> {
    expect(this.errors).toEqual([]);
    const have = await this.system(), old = new Map([...this.ids].map(([a, b]) => [b, a]));
    const translated = (v: unknown): unknown => (Array.isArray(v) ? v.map(translated)
      : v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).map(([k, x]) => [k, k === 'name' ? x : translated(x)]))
      : typeof v === 'string' ? old.get(v) ?? v : v);
    const project = want.projects?.[0]?.id;
    const known = new Set<unknown>();
    for (const [type, list] of Object.entries(want)) for (const e of list) {
      const id = this.ids.get(e.id as string);
      known.add(id);
      const found = have[type]?.find((x) => x.id === id);
      // the editor names everything; an original without a name has nothing to compare there
      const twin = found && e.name === undefined ? { ...found, name: undefined } : found;
      expect(alike(translated(twin), e, project, rootDef(type)!), `${type}/${e.id as string}`).toEqual(alike(e, e, project, rootDef(type)!));
    }
    return Object.entries(have).flatMap(([type, list]) => list.filter((e) => !known.has(e.id)).map((e) => `${type}/${String(e.name ?? e.id)}`));
  }
}

const page = (p: Page, selector: string) => p.locator(selector);

/**
 * `copy` without what does not count: the ids of nested pieces, the project
 * an element is claimed for when there is only one, that what has an enumeration is one, and the order of the references.
 */
function alike(copy: unknown, original: unknown, project: unknown, def: DefName, nested = false): unknown {
  if (!copy || !original || typeof copy !== 'object' || typeof original !== 'object') return copy;
  return Object.fromEntries(Object.entries(copy)
    // what refers to a piece is compared, so its own id says nothing more (`step-save` is in every use case)
    .filter(([k, v]) => (k === 'id' ? !nested || def === 'EnumValueEntity' : k in original || !((k === 'projectId' && v === project) || (k === 'enum' && 'enumId' in original))))
    .map(([k, v]) => {
      const f = fieldsOf(def).find((x) => x.name === k), o = (original as Piece)[k];
      if (f?.kind === 'refs') return [k, [...v as string[]].sort()];
      if (f?.kind === 'object') return [k, alike(v, o, project, f.of!, true)];
      if (f?.kind === 'list') return [k, (v as unknown[]).map((x, i) => alike(x, (o as unknown[] | undefined)?.[i], project, f.of!, true))];
      return [k, v];
    }));
}
