import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing, dir: string;
beforeAll(async () => { browsing = await Browsing.start(); dir = mkdtempSync(join(tmpdir(), 'modux-page-')); });
afterAll(async () => { await browsing?.stop(); rmSync(dir, { recursive: true, force: true }); });

it('exports the view as one page that is explored on its own', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 }), { page } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'boundedContexts/sales.yaml': 'id: sales\nname: Sales\n',
      'aggregates/order.yaml': 'id: order\nname: Order\nboundedContextId: sales\ndescription: What a customer <b>asks</b> for\n',
      'externalSystems/bank.yaml': 'id: bank\nname: Bank\n',
      'externalSystems/ledger.yaml': 'id: ledger\nname: Ledger\n',
      'externalSystems/mail.yaml': 'id: mail\nname: Mail\n',
      'archimateRelations/pays.yaml': 'id: pays\ntype: flow\nsourceId: order\ntargetId: bank\n',
      'archimateRelations/notes.yaml': 'id: notes\ntype: flow\nlabel: every payment\nsourceId: bank\ntargetId: ledger\n',
    }));
    const nodes = { sales: { x: 200, y: 200 }, order: { x: 200, y: 210 }, bank: { x: 600, y: 200 }, ledger: { x: 900, y: 200 }, mail: { x: 600, y: 450 } };
    localStorage.setItem('archi-harness-view', JSON.stringify({ viewId: 'v', name: 'Payments & more', memberIds: Object.keys(nodes),
      geometry: { nodes, edges: {}, sizes: { sales: { w: 280, h: 180 } }, expanded: ['sales'] } }));
  });
  await page.reload();
  await page.locator('archi-shell button[data-page]').click();
  await expect.poll(() => page.evaluate(() => localStorage.getItem('archi-harness-page'))).toBeTruthy();
  const file = join(dir, 'payments.modux-view.html');
  writeFileSync(file, (await page.evaluate(() => localStorage.getItem('archi-harness-page')))!);
  expect(editor.errors).toEqual([]);

  const errors: string[] = [], asked: string[] = [];
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
  page.on('pageerror', (e) => errors.push(e.message));
  page.on('request', (r) => asked.push(r.url()));
  await page.goto(pathToFileURL(file).href);
  expect(await page.title()).toBe('Payments & more');
  const lit = () => page.locator('main [data-node]:not(.off)').evaluateAll((all) => all.map((g) => (g as SVGElement).dataset.node).sort());
  const button = (name: string) => page.getByRole('button', { name, exact: true });
  expect(await lit()).toEqual(['bank', 'ledger', 'mail', 'order', 'sales']);

  await page.locator('main [data-node=order]').click();
  expect(await page.locator('#side .text').textContent()).toBe('What a customer <b>asks</b> for');
  expect(await lit()).toEqual(['bank', 'order', 'sales']);
  await button('Everything it leads to').click();
  expect(await lit()).toEqual(['bank', 'ledger', 'order', 'sales']);
  expect(await page.locator('main [data-edge]:not(.off)').count()).toBe(2);
  if (process.env.SHOT) await page.screenshot({ path: process.env.SHOT });

  await page.locator('#side li', { hasText: 'Bank' }).getByRole('button').click();
  expect(await page.locator('#side ul').innerText()).toContain('every payment');
  await page.locator('#to').selectOption('order');
  expect(await page.locator('#route').innerText()).toContain('The arrows go the other way');
  await page.locator('#to').selectOption('mail');
  expect(await page.locator('#route').innerText()).toContain('Nothing in this view joins them');

  await page.keyboard.press('Escape');
  await page.locator('#search').fill('ledg');
  await page.locator('#list button').click();
  await button('Everything that leads to it').click();
  expect(await lit()).toEqual(['bank', 'ledger', 'order', 'sales']);

  // moving the paper is not choosing, and the wheel zooms
  const svg = page.locator('main svg'), before = await svg.getAttribute('viewBox');
  await page.mouse.move(1000, 850); await page.mouse.down(); await page.mouse.move(1100, 800, { steps: 4 }); await page.mouse.up();
  expect(await svg.getAttribute('viewBox')).not.toBe(before);
  expect(await page.locator('#side h2').innerText()).toBe('Ledger');
  const wide = async () => Number((await svg.getAttribute('viewBox'))!.split(' ')[2]), was = await wide();
  await page.mouse.wheel(0, -300);
  await expect.poll(wide).toBeLessThan(was);
  await button('Fit view').or(page.locator('#fit')).first().click();
  expect(await svg.getAttribute('viewBox')).toBe(before);
  expect(errors).toEqual([]);
  expect(asked).toEqual([pathToFileURL(file).href]);
});
