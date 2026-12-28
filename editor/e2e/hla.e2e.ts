/** An HLA is told over the views of the project, and what they show knows it. */
import { writeFileSync } from 'node:fs';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('a design gathers an analysis, a view with its comment and a decision', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'functionalAnalyses/af.yaml': 'id: af\nname: Order payments\n',
      'decisions/adr.yaml': 'id: adr\nname: Answer first\n',
      'useCases/uc.yaml': 'id: uc\nname: PayOrder\n',
    }));
    localStorage.setItem('archi-harness-view', 'viewId: pay\nname: Paying\nmemberIds: [uc]\ngeometry: {nodes: {uc: {x: 200, y: 200}}, edges: {}}\n');
  });
  await page.reload();
  const panel = page.locator('archi-shell .props');
  await page.locator('archi-shell select').filter({ hasText: 'New element of any type' }).selectOption('hlas');
  const fill = async (label: string, text: string) => { const input = panel.getByLabel(label); await input.fill(text); await input.press('Enter'); };
  await panel.getByText('Print profiles', { exact: false }).click();
  await panel.getByLabel('HLA · ISO/IEC/IEEE 42010').check();
  await panel.getByLabel('Baseline architecture').fill('Single site');
  await panel.getByLabel('Baseline architecture').blur();
  await expect.poll(async () => (await editor.system()).hlas?.[0]).toMatchObject({
    baseline: 'Single site', reviewProfiles: ['TOGAF', 'ISO_42010'],
  });
  await fill('+ functional analysis…', 'Order payments');
  await fill('+ view of the project…', 'Paying');
  await fill('What to see in Paying', 'The happy path');
  await fill('+ decision…', 'Answer first');
  await expect.poll(async () => (await editor.system()).hlas?.[0]).toMatchObject({
    analysisIds: ['af'], decisionIds: ['adr'], views: [{ view: 'views/this.modux-view.yaml', comment: 'The happy path' }],
  });

  await page.locator('archi-shell .row.child[data-id="uc"]').click();
  await panel.getByRole('button', { name: 'Where it is used' }).click();
  await expect.poll(() => panel.innerText()).toMatch(/Designs \(HLA\) that show it/i);
  expect(editor.errors).toEqual([]);
});

it('the view of a design leaves its image, clean and with the names of now', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  const image = () => page.evaluate(() => localStorage.getItem('archi-harness-image'));
  const save = () => page.evaluate(() => (window as unknown as { __moduxSave(): Promise<void> }).__moduxSave());
  const start = async (hlas: Record<string, string>) => {
    await page.evaluate((files) => {
      localStorage.removeItem('archi-harness-image');
      localStorage.setItem('archi-harness-catalog', JSON.stringify(files));
      localStorage.setItem('archi-harness-view', 'viewId: pay\nname: Paying\nmemberIds: [bc, uc, order]\ngeometry: {nodes: {bc: {x: 200, y: 80}, uc: {x: 200, y: 260}, order: {x: 520, y: 260}}, edges: {}}\n');
    }, {
      'boundedContexts/bc.yaml': 'id: bc\nname: Payments\nuseCaseIds: [uc]\naggregateIds: [order]\n',
      'useCases/uc.yaml': 'id: uc\nname: Pay <now> & go\n', 'aggregates/order.yaml': 'id: order\nname: Order\n', ...hlas,
    });
    await page.reload();
    await page.locator('archi-shell g[data-node-id="uc"]').waitFor();
  };
  await start({});
  await save();
  expect(await image(), 'nobody tells this view').toBeNull();

  await start({ 'hlas/h.yaml': 'id: h\nname: Design\nviews: [{view: views/this.modux-view.yaml}]\n' });
  await page.locator('archi-shell g[data-node-id="uc"]').click(); // what is selected is not in the image
  await save();
  const first = (await image())!;
  if (process.env.IMAGE) writeFileSync(process.env.IMAGE, first);
  expect(first).not.toMatch(/var\(|<!--|data-resize|cursor|<title|foreignObject|#0000FF/);
  await save();
  expect(await image(), 'the same view gives the same file').toBe(first);
  const read = await page.evaluate(async (text) => {
    const doc = new DOMParser().parseFromString(text, 'image/svg+xml');
    const drawn = new Image();
    drawn.src = URL.createObjectURL(new Blob([text], { type: 'image/svg+xml' }));
    await drawn.decode();
    return { error: !!doc.querySelector('parsererror'), shows: JSON.parse(doc.documentElement.getAttribute('data-shows')!), words: doc.documentElement.textContent, lines: doc.querySelectorAll('path[marker-end], path[marker-start]').length, width: drawn.width };
  }, first);
  expect(read).toMatchObject({ error: false, shows: { bc: 'Payments', uc: 'Pay <now> & go', order: 'Order' }, words: expect.stringContaining('Pay <now>') });
  expect(read.lines).toBeGreaterThan(0);
  expect(read.width).toBeGreaterThan(300);
  expect(await page.locator('modux-canvas').count(), 'the canvas it was drawn with is gone').toBe(1);
  expect(editor.errors).toEqual([]);
});
