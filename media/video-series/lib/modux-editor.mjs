// The editor of the IntelliJ plugin, in its harness page (no IDE around it, the same component and
// the same files), served by Vite from editor/. Each shot starts from what the rehearsal of the one
// before saved, in build/<episode>/state-<shot>.json, so any of them can be filmed again alone.
import { readFileSync, writeFileSync, mkdirSync, rmSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join, resolve } from 'node:path';

const EDITOR = process.env.MODUX_HARNESS ?? 'http://localhost:5299';

/** Opening and saving for one episode. `project`: the file the IDE's New Catalog writes, {path: yaml}. */
export function editorOf(episode, project) {
  const WORK = resolve(dirname(fileURLToPath(import.meta.url)), '../build', episode), NEW = project;
  let opened;

  /** `view`: the view it is drawn in, one per level; what the others have stays in the state. */
  async function openEditor(film, page, from, view = 'Hello world') {
    const state = from ? JSON.parse(readFileSync(join(WORK, `state-${from}.json`), 'utf8')) : { 'archi-harness-catalog': JSON.stringify(NEW) };
    const views = JSON.parse(state.views ?? '{}');
    state['archi-harness-view'] = views[view] ?? JSON.stringify({ viewId: view, name: view, memberIds: [], geometry: { nodes: {}, edges: {} } });
    delete state.views;
    opened = { view, views };
    await page.goto(`${EDITOR}/archi-plugin-harness.html`);
    await page.evaluate((s) => { localStorage.clear(); for (const [k, v] of Object.entries(s)) if (v) localStorage.setItem(k, v); }, state);
    await page.reload();
    await film.wait(async () => (await page.locator('archi-shell .palette').count()) > 0);
    await page.addStyleTag({ content: 'body > button { display: none !important }' });
    await page.evaluate(() => { window.__opened = true; });
    await film.idle(1);
  }

  /** Saves as Ctrl+S does, and leaves the state for the next shot and the files for the commands. */
  async function save(film, page, as) {
    // Vite reloads the page when a source of the editor changes, and what was being drawn is lost
    if (!await page.evaluate(() => window.__opened)) throw new Error('the page was reloaded in the middle of the shot');
    if (film.constructor.name !== 'Rehearsal') return;   // filmed at the same time as the others: the states are the rehearsal's
    await page.evaluate(() => { window.__saved = false; window.__moduxSave().then(() => { window.__saved = true; }); });
    await film.wait(() => page.evaluate(() => window.__saved));
    const state = await page.evaluate(() => Object.fromEntries(['archi-harness-catalog', 'archi-harness-view'].map((k) => [k, localStorage.getItem(k)])));
    state.views = JSON.stringify({ ...opened.views, [opened.view]: state['archi-harness-view'] });
    mkdirSync(WORK, { recursive: true });
    writeFileSync(join(WORK, `state-${as}.json`), JSON.stringify(state));
    const model = join(WORK, 'project/.modux');
    rmSync(model, { recursive: true, force: true });
    for (const [path, content] of Object.entries(JSON.parse(state['archi-harness-catalog']))) {
      const file = join(model, path.replace(/^\.modux\//, ''));
      mkdirSync(dirname(file), { recursive: true });
      writeFileSync(file, content);
    }
  }
  return { openEditor, save };
}

export const props = (page) => page.locator('archi-shell .props');
export const row = (page, name, kind) => page.locator('archi-shell .tree .row[data-id]', { hasText: name }).filter({ hasText: kind }).first();
const canvas = (page) => page.locator('modux-canvas').boundingBox();
const node = (page, name) => page.locator('modux-canvas g[data-node-id]', { hasText: name });

export async function box(page, id) { return page.locator(`modux-canvas g[data-node-id="${id}"]`).first().locator('rect, path').first().boundingBox(); }
export async function idOf(page, name, kind) { return row(page, name, kind).getAttribute('data-id'); }

export async function drag(film, hand, from, to, seconds = 0.9) {
  await hand.moveTo(from, 0.5);
  await hand.page.evaluate(() => window.__cursor?.press(true));
  await hand.page.mouse.down();
  await film.play(0.1);
  await hand.moveTo(to, seconds);
  await film.play(0.1);
  await hand.page.mouse.up();
  await hand.page.evaluate(() => window.__cursor?.press(false));
  await film.play(0.3);
}

/** Drops something from the palette on the canvas, `dx, dy` from its centre, and names it. */
export async function drop(film, hand, tool, name, dx, dy) {
  const { page } = hand;
  await nothing(film, page);
  const item = page.locator('archi-shell .palette .pitem', { has: page.locator(`.lbl:text-is("${tool}")`) }).first();
  await item.scrollIntoViewIfNeeded();
  const b = await item.boundingBox(), c = await canvas(page);
  await drag(film, hand, { x: b.x + b.width / 2, y: b.y + b.height / 2 }, { x: c.x + c.width / 2 + dx, y: c.y + c.height / 2 + dy });
  await rename(film, hand, name);
}
export async function rename(film, hand, name) {
  const input = props(hand.page).locator('.form input').first();
  await hand.click(input, { move: 0.35 });
  await hand.page.keyboard.press('ControlOrMeta+a');
  await hand.type(name);
  await hand.press('Enter', 0.3);
}
/** The person who uses it: an actor, who in these systems is not asked who they are. */
export async function person(film, hand, name, dx, dy) {
  await drop(film, hand, 'Actor', name, dx, dy);
  await hand.click(props(hand.page).locator('[data-anonymous]'), { move: 0.4 });
  await film.play(0.4);
}
/** Off camera: nothing selected, so the canvas has all the room. */
export async function nothing(film, page) {
  if (!await props(page).count()) return;
  const c = await canvas(page);
  await page.mouse.click(c.x + 6, c.y + 6);
  await film.wait(async () => !(await props(page).count()));
}
export async function put(film, hand, label, text) {
  await hand.fill(props(hand.page).getByLabel(label, { exact: true }), text, { move: 0.4 });
  await hand.press('Enter', 0.35);
}
/** A list opens outside the page, where the camera does not reach: the choice is made at once. */
export async function choose(film, hand, select, option) {
  await hand.moveTo(select, 0.5);
  await film.play(0.2);
  await select.selectOption(option);
  await film.play(0.5);
}
/** Something that already exists, from the catalog to the canvas. */
export async function place(film, hand, name, kind, dx, dy) {
  const { page } = hand;
  await nothing(film, page);
  const r = row(page, name, kind);
  await r.scrollIntoViewIfNeeded();
  const b = await r.boundingBox(), c = await canvas(page);
  await drag(film, hand, { x: b.x + 60, y: b.y + b.height / 2 }, { x: c.x + c.width / 2 + dx, y: c.y + c.height / 2 + dy });
  await nothing(film, page);
}
/** Makes a box bigger, by its lower right corner. */
export async function grow(film, hand, id, dx, dy) {
  const { page } = hand;
  await nothing(film, page);
  const b = await box(page, id);
  await hand.moveTo({ x: b.x + b.width / 2, y: b.y + 12 }, 0.4);
  await page.mouse.click(b.x + b.width / 2, b.y + 12);
  await film.play(0.2);
  const corners = await Promise.all((await page.locator(`modux-canvas g[data-node-id="${id}"] [data-resize]`).all()).map((h) => h.boundingBox()));
  const k = corners.sort((p, q) => q.x + q.y - p.x - p.y)[0], from = { x: k.x + k.width / 2, y: k.y + k.height / 2 };
  await drag(film, hand, from, { x: from.x + dx, y: from.y + dy }, 0.7);
  await nothing(film, page);
}
/** Traces a line from one to the other, by their titles. */
export async function connect(film, hand, from, to) {
  const { page } = hand;
  await nothing(film, page);
  await hand.click(page.locator('archi-shell .toolbar button', { hasText: 'Magic connector' }), { move: 0.5 });
  const a = await box(page, from), b = await box(page, to);
  await drag(film, hand, { x: a.x + a.width / 2, y: a.y + 12 }, { x: b.x + b.width / 2, y: b.y + 12 });
  if (!await page.locator('archi-shell .menu').count()) await page.keyboard.press('Escape');
}
export { canvas, node };
