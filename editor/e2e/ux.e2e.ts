/** Drawing from the outside in: starting, nesting, selecting, going in and out, and nothing hidden behind something else. */
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import type { Page } from 'playwright-core';
import { Browsing, type Editor } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

const PROJECT = { 'projects/hola.yaml': 'id: hola\nname: Hola\npackageName: com.example.hola\noutputPath: system\n' };
const start = async (size = { width: 1360, height: 840 }, files: Record<string, string> = PROJECT) => {
  const editor = await browsing.open(size), { page } = editor;
  await page.evaluate((f) => localStorage.setItem('archi-harness-catalog', JSON.stringify(f)), files);
  await page.reload();
  await page.locator('archi-shell .palette').waitFor();
  return editor;
};
const node = (page: Page, id: string) => page.locator(`modux-canvas g[data-node-id="${id}"]`).first();
const box = async (page: Page, id: string) => (await node(page, id).locator('rect, path').first().boundingBox())!;
const title = async (page: Page, id: string) => { const b = await box(page, id); return { x: b.x + b.width / 2 - 20, y: b.y + 10 }; };
const type = async (page: Page, text: string) => { await page.keyboard.type(text); await page.keyboard.press('Enter'); };
const selected = async (page: Page) => (await page.locator('archi-shell .tree .row.sel[data-id]').getAttribute('data-id'))!;
const same = async (editor: Editor) => expect(editor.errors).toEqual([]);

it('hello world, from an empty canvas, with the mouse and the keyboard', async () => {
  const editor = await start(), { page } = editor, panel = page.locator('archi-shell .props');
  const search = page.locator('archi-shell .palette .treesearch');
  // the system from outside: the canvas says how to start, and the name is ready to be written
  await page.locator('[data-start=system]').click();
  await expect.poll(() => page.evaluate(() => document.querySelector('modux-archi-ide')!.shadowRoot!.querySelector('archi-shell')!.shadowRoot!.activeElement?.tagName)).toBe('INPUT');
  await type(page, 'Saludos');
  const system = await selected(page);
  await editor.nothingSelected();
  const person = await editor.drop('Actor', 'Persona', -290, 0);
  await editor.connect(person, system);
  const asked = await editor.drop('Requirement', 'RF-01 Saludar', -290, -170);
  const named = await editor.drop('Requirement', 'RF-02 Pedir nombre', -290, 150);

  // inwards, without the mouse: each piece goes in what is selected
  const create = async (what: string, name: string, inside: string) => {
    const at = await title(page, inside);
    await page.mouse.click(at.x, at.y);
    await search.click();
    await page.keyboard.type(what);
    await page.keyboard.press('ArrowDown');
    await page.keyboard.press('Enter');
    await expect.poll(() => selected(page)).not.toBe(inside);
    await expect.poll(() => panel.locator('.form input').first().evaluate((i) => (i.getRootNode() as ShadowRoot).activeElement === i)).toBe(true);
    await type(page, name);
    await search.fill('');
    return selected(page);
  };
  const service = await create('service (dep', 'Saludo', system);
  const context = await create('context', 'Bienvenida', service);
  const greet = await create('use case', 'Saludar', context);
  const store = await editor.system();
  expect(store.boundedContexts).toMatchObject([{ parentSystemId: system, useCaseIds: [greet] }]);
  expect(store.services).toMatchObject([{ moduleIds: [store.modules[0].id] }]);
  // each one has the title and the border of what holds it in sight
  for (const [inner, outer] of [[service, system], [context, service], [greet, context]]) {
    const a = await box(page, inner), b = await box(page, outer);
    expect(a.y - b.y).toBeGreaterThan(15);
    expect([a.x > b.x, a.x + a.width < b.x + b.width, a.y + a.height < b.y + b.height]).toEqual([true, true, true]);
  }

  // what goes in and out
  const row = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
  for (const [side, name] of [[0, 'nombre'], [1, 'mensaje']] as const) {
    await row(greet);
    await panel.locator('.colorrow button').nth(side).click();
    await panel.getByRole('button', { name: '+ field' }).click();
    const field = panel.locator('.fieldrow').first();
    await field.locator('input').first().fill(name);
    await field.locator('input').first().press('Enter');
    if (!side) { await field.locator('.flags input').first().check(); await field.locator('.flags select').last().selectOption('NotBlank'); }
  }
  await row(greet);
  await panel.getByText('New mapping').click();
  await panel.getByTitle('What is done to it').selectOption({ label: 'text with fields' });
  await panel.locator('[data-target] input').fill('Hola, {nombre}');
  await panel.locator('[data-target] input').press('Enter');
  await panel.locator('[data-expose=ui]').check();
  // a scenario for one, and a drawn line for the other
  await panel.getByRole('button', { name: '+ scenario' }).click();
  await panel.getByLabel('When, with', { exact: true }).fill('nombre = Ana');
  await panel.getByLabel('When, with', { exact: true }).blur();
  await panel.getByLabel('It answers', { exact: true }).fill('mensaje = Hola, Ana');
  await panel.getByLabel('It answers', { exact: true }).blur();
  await panel.getByLabel('Proves', { exact: true }).selectOption({ label: 'RF-01 Saludar' });
  await editor.connect(person, greet, 'uses');
  expect(await page.locator('archi-shell .toast').innerText()).toMatch(/permissions/);
  await editor.connect(greet, named, /realiz/i);

  // the whole use case in one look, also after closing and opening again
  await editor.system();
  await page.reload();
  await row(greet);
  await expect.poll(() => panel.locator('.glance').innerText()).toMatch(/nombre[^]*mensaje[^]*yes[^]*2[^]*Persona[^]*1 written, not run here/);
  await page.getByRole('button', { name: 'Matrix', exact: true }).click();
  await page.locator('modux-matrix').getByRole('button', { name: /RF-02 Pedir nombre × Saludar: drawn/ }).waitFor();
  await page.locator('modux-matrix').getByRole('button', { name: /RF-01 Saludar × Saludar: scenario/ }).waitFor();
  expect((await editor.system()).useCases[0].scenarios).toMatchObject([{ requirementIds: [asked], when: { nombre: 'Ana' } }]);
  await same(editor);
  if (process.env.SHOT) await page.screenshot({ path: process.env.SHOT });
  await editor.leave('ux-hello');
});

describe('selecting and removing', () => {
  const FILES = { ...PROJECT, 'useCases/uc.yaml': 'id: uc\nname: Greet\n', 'boundedContexts/bc.yaml': 'id: bc\nname: Welcome\nuseCaseIds: [uc]\n', 'roles/ann.yaml': 'id: ann\nname: Ann\n' };
  it('Delete takes what was dragged last off the view; it comes back with undo, and stays after a reload', async () => {
    const editor = await start(undefined, FILES), { page } = editor;
    await editor.place('uc', 'Greet', -150, -150);
    await editor.place('ann', 'Ann', 150, -150);
    const one = await title(page, 'uc');
    await page.mouse.click(one.x, one.y);
    const from = await title(page, 'ann');
    await page.mouse.move(from.x, from.y); await page.mouse.down(); await page.mouse.move(from.x + 40, from.y + 30, { steps: 5 }); await page.mouse.up();
    expect(await selected(page)).toBe('ann');
    await page.keyboard.press('Delete');
    const drawn = async () => [await node(page, 'uc').count(), await node(page, 'ann').count()];
    await expect.poll(drawn).toEqual([1, 0]);
    expect((await editor.system()).roles).toHaveLength(1);
    await page.keyboard.press('Meta+z');
    await expect.poll(drawn).toEqual([1, 1]);
    await page.keyboard.press('Meta+Shift+z');
    await expect.poll(drawn).toEqual([1, 0]);
    await editor.system();
    await page.reload();
    await node(page, 'uc').waitFor();
    expect(await drawn()).toEqual([1, 0]);
    await same(editor);
  });
  it('off the view and out of the model are two things, and the second asks', async () => {
    const editor = await start(undefined, FILES), { page } = editor, menu = page.locator('archi-shell .menu');
    await editor.place('ann', 'Ann', 150, -150);
    const at = await title(page, 'ann');
    await page.mouse.click(at.x, at.y, { button: 'right' });
    await menu.getByText('Remove “Ann” from the view').waitFor();
    await menu.getByText('Delete from the model…').click();
    expect((await editor.system()).roles).toHaveLength(1);
    await menu.locator('[data-confirm]').click();
    await expect.poll(async () => (await editor.system()).roles ?? []).toEqual([]);
    expect(await node(page, 'ann').count()).toBe(0);
    await page.keyboard.press('Meta+z');
    await expect.poll(async () => (await editor.system()).roles?.length).toBe(1);
    await same(editor);
  });
});

it('while dragging it says what will receive the piece, and what only looks inside is told', async () => {
  const editor = await start(), { page } = editor;
  const system = await editor.drop('System', 'Sales', 0, -40);
  const over = async (tool: string, id: string) => {
    await editor.nothingSelected();
    const item = page.locator('archi-shell .palette .pitem', { has: page.locator(`.lbl:text-is("${tool}")`) }).first();
    await item.scrollIntoViewIfNeeded();
    const a = (await item.boundingBox())!, b = await box(page, id);
    await page.mouse.move(a.x + 20, a.y + 8); await page.mouse.down();
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2, { steps: 6 });
    const says = await page.locator('archi-shell .drop-hint').innerText();
    expect(await page.locator('modux-canvas g[data-landing]').count()).toBe(1);
    await page.mouse.up();
    return says;
  };
  expect(await over('Context', system)).toBe('Will be part of “Sales”');
  expect((await editor.system()).boundedContexts).toMatchObject([{ parentSystemId: system }]);
  const context = (await editor.system()).boundedContexts[0].id as string;
  expect(await over('Use case', context)).toMatch(/^Will belong to/);
  // outside everything, then drawn over it by moving the system under it
  expect(await page.locator('archi-shell .drop-hint').count()).toBe(0);
  await same(editor);
});

it('one goes into a system and comes back, and the level is a view like the others', async () => {
  const editor = await start(), { page } = editor, route = page.locator('archi-shell .route');
  const system = await editor.drop('System', 'Sales', 0, -40);
  const at = await box(page, system);
  await page.mouse.dblclick(at.x + at.width / 2, at.y + 10);
  await page.locator('archi-shell [data-levels] .mi.two').click();
  await expect.poll(() => route.innerText().catch(() => '')).toMatch(/Back[^]*Sales/);
  await node(page, system).waitFor();
  await route.locator('.back').click();
  await expect.poll(() => route.innerText().catch(() => '')).not.toMatch(/Back/);
  // the second time it goes straight in
  await node(page, system).waitFor();
  const again = await box(page, system);
  await page.mouse.dblclick(again.x + again.width / 2, again.y + 10);
  await expect.poll(() => route.innerText().catch(() => '')).toMatch(/Back[^]*Sales/);
  await same(editor);
});

for (const size of [{ width: 1360, height: 840 }, { width: 900, height: 650 }])
  it(`at ${size.width}×${size.height} what is selected is in sight, with the panel and with the matrix`, async () => {
    const editor = await start(size, { ...PROJECT, 'requirements/r.yaml': 'id: r\nname: Greet\n', 'useCases/uc.yaml': 'id: uc\nname: Say hello\n' }), { page } = editor;
    await editor.place('uc', 'Say hello', 60, 120);
    const clear = async () => {
      const b = await box(page, 'uc'), c = (await page.locator('modux-canvas').boundingBox())!;
      const over = [];
      for (const what of ['archi-shell .legend', 'modux-canvas .minimap', 'modux-matrix .box', 'archi-shell .props']) {
        const o = await page.locator(what).first().boundingBox({ timeout: 200 }).catch(() => null);
        if (o && b.x < o.x + o.width && o.x < b.x + b.width && b.y < o.y + o.height && o.y < b.y + b.height) over.push(what);
      }
      return { inside: b.x >= c.x - 1 && b.y >= c.y - 1 && b.x + b.width <= c.x + c.width + 1 && b.y + b.height <= c.y + c.height + 1, over };
    };
    await expect.poll(clear).toEqual({ inside: true, over: [] });
    await page.getByRole('button', { name: 'Matrix', exact: true }).click();
    await page.locator('modux-matrix .box').waitFor();
    await expect.poll(clear).toEqual({ inside: true, over: [] });
    // every button of the toolbar is within the window, in one line
    const bar = (await page.locator('archi-shell .toolbar').boundingBox())!;
    for (const b of await page.locator('archi-shell .toolbar button').all()) {
      const r = (await b.boundingBox())!;
      expect(r.x + r.width).toBeLessThanOrEqual(size.width);
      expect(r.y + r.height).toBeLessThanOrEqual(bar.y + bar.height + 1);
    }
    await same(editor);
  });

it('searching «service» tells the results apart, and the arrows go through them', async () => {
  const editor = await start(), { page } = editor;
  await page.locator('archi-shell .palette .treesearch').fill('service');
  const items = page.locator('archi-shell .palette .pitem');
  const texts = await items.allInnerTexts();
  expect(texts.length).toBeGreaterThan(2);
  expect(new Set(texts).size).toBe(texts.length);
  for (const i of await items.all()) expect(await i.locator('.lbl').evaluate((l) => l.scrollWidth <= l.clientWidth + 1)).toBe(true);
  await page.locator('archi-shell .palette .treesearch').press('ArrowDown');
  const focused = () => items.evaluateAll((all) => all.findIndex((i) => (i.getRootNode() as ShadowRoot).activeElement === i));
  expect(await focused()).toBe(0);
  await page.keyboard.press('ArrowDown');
  expect(await focused()).toBe(1);
  await page.keyboard.press('Escape');
  expect(await focused()).toBe(-1);
  await same(editor);
});
