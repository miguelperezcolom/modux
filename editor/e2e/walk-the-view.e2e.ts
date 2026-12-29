import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing, dir: string;
beforeAll(async () => { browsing = await Browsing.start(); dir = mkdtempSync(join(tmpdir(), 'modux-walk-')); });
afterAll(async () => { await browsing?.stop(); rmSync(dir, { recursive: true, force: true }); });

it('walks a workflow and a use case on the drawing, in the editor and in the exported page', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 }), { page } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'boundedContexts/sales.yaml': 'id: sales\nname: Sales\n',
      'aggregates/order.yaml': 'id: order\nname: Order\nboundedContextId: sales\n',
      'domainEvents/placed.yaml': 'id: placed\nname: OrderPlaced\naggregateId: order\n',
      'roles/manager.yaml': 'id: manager\nname: Manager\n',
      'useCases/pay.yaml': `id: pay
name: PayOrder
steps:
- {id: read, name: Read the order, type: ReadAggregate, aggregateId: order}
- {id: tell, name: Tell the bank, type: Custom, intent: Ask the bank for the money}
`,
      'workflows/checkout.yaml': `id: checkout
name: Checkout
triggerEvent: OrderPlaced
steps:
- {id: approve, name: Approve, type: USER_TASK, roleId: manager}
- {id: charge, name: Charge, type: ACTION, targetUseCaseId: pay, dependsOnStepIds: [approve]}
`,
    }));
    const nodes = { sales: { x: 250, y: 200 }, order: { x: 180, y: 210 }, pay: { x: 330, y: 210 }, placed: { x: 250, y: 420 }, manager: { x: 900, y: 420 }, checkout: { x: 700, y: 200 } };
    localStorage.setItem('archi-harness-view', JSON.stringify({ viewId: 'v', name: 'Checkout', memberIds: Object.keys(nodes),
      geometry: { nodes, edges: {}, sizes: { sales: { w: 360, h: 180 } }, expanded: ['sales'] } }));
  });
  await page.reload();
  const before = await editor.system(), all = ['checkout', 'manager', 'order', 'pay', 'placed', 'sales'];
  const panel = page.locator('modux-walkthrough'), canvas = page.locator('archi-shell .canvas-wrap');
  const lit = () => canvas.locator('g[data-node-id]').evaluateAll((nodes) => nodes.filter((g) => g.getAttribute('opacity') !== '0.25').map((g) => g.getAttribute('data-node-id')).sort());
  const select = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();

  await select('checkout');
  await panel.waitFor();
  await page.mouse.move(5, 5);
  await expect.poll(lit).toEqual(all); // walking is asked for
  await panel.getByRole('button', { name: 'On the drawing' }).click();
  await expect.poll(lit).toEqual(['checkout', 'manager']);
  await panel.getByRole('button', { name: 'Next' }).click();
  await expect.poll(lit).toEqual(['checkout', 'pay', 'sales']);
  await select('pay');
  expect(await panel.locator('section').innerText()).toContain('Reads an aggregate: Order.');

  // what is exported is the view, not the walk that is on
  await panel.getByRole('button', { name: 'On the drawing' }).click();
  await page.locator('archi-shell button[data-page]').click();
  await expect.poll(() => page.evaluate(() => localStorage.getItem('archi-harness-page'))).toBeTruthy();
  const html = (await page.evaluate(() => localStorage.getItem('archi-harness-page')))!, file = join(dir, 'checkout.html');
  expect(html).not.toContain('opacity="0.25"');
  await select('manager');
  await expect.poll(lit).toEqual(all);
  expect(await editor.system()).toEqual(before);
  expect(editor.errors).toEqual([]);

  writeFileSync(file, html);
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(e.message));
  await page.goto(pathToFileURL(file).href);
  const shown = () => page.locator('main [data-node]:not(.off)').evaluateAll((nodes) => nodes.map((g) => (g as SVGElement).dataset.node).sort());
  const stop = page.locator('#stop');
  await page.getByRole('button', { name: '▶ Checkout' }).click();
  expect(await stop.innerText()).toContain('Starts when OrderPlaced occurs.');
  expect(await shown()).toEqual(['checkout', 'placed']);
  expect(await page.locator('#previous').isDisabled()).toBe(true);
  await page.locator('#next').click();
  await page.keyboard.press('Enter'); // the button keeps the focus
  expect(await page.locator('#side .kind').innerText()).toBe('Step 3 of 3');
  expect(await stop.innerText()).toContain('Run the PayOrder use case.');
  expect(await shown()).toEqual(['checkout', 'pay', 'sales']);
  await page.keyboard.press('ArrowLeft');
  expect(await shown()).toEqual(['checkout', 'manager']);
  await page.keyboard.press('Escape');
  expect(await shown()).toEqual(all);
  await page.locator('main [data-node=pay]').click();
  await page.getByRole('button', { name: '▶ Walk step by step' }).click();
  expect(await shown()).toEqual(['order', 'pay', 'sales']);
  await page.keyboard.press('ArrowRight');
  expect(await stop.innerText()).toContain('Ask the bank for the money');
  expect(errors).toEqual([]);
});
