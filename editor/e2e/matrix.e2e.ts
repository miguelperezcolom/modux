/** One type against another: the marks say what is related, and what has nothing stands out. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('requirements against use cases, then use cases against events, and each mark can be gone to', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'requirements/once.yaml': 'id: once\nname: Paid once\nresolvedByIds: [pay]\n',
    'requirements/receipt.yaml': 'id: receipt\nname: Receipt\n',
    'useCases/pay.yaml': 'id: pay\nname: PayOrder\nsteps: [{id: s, operationId: op}]\n',
    'useCases/list.yaml': 'id: list\nname: ListOrders\n',
    'aggregates/order.yaml': 'id: order\nname: Order\noperations: [{id: op, name: pay, emits: OrderPaid}]\n',
    'domainEvents/paid.yaml': 'id: paid\nname: OrderPaid\n',
  })));
  await page.reload();
  await page.getByRole('button', { name: 'Matrix', exact: true }).click();
  const box = page.locator('modux-matrix .box');
  await expect.poll(() => box.innerText()).toMatch(/With nothing · rows: 1 · columns: 1/);
  expect(await box.locator('th.none').allInnerTexts()).toEqual(['ListOrders', 'Receipt']);
  await box.getByRole('button', { name: 'Paid once × PayOrder' }).click();
  await expect.poll(() => page.locator('archi-shell .row.child.sel').innerText()).toMatch(/Paid once/);

  await box.getByLabel('Rows').selectOption('useCases');
  await box.getByLabel('Columns').selectOption('domainEvents');
  await box.getByRole('button', { name: 'PayOrder × OrderPaid' }).waitFor();
  expect(await box.locator('td button').count()).toBe(1);
  if (process.env.SHOT) await page.screenshot({ path: process.env.SHOT });

  // it follows the model
  await page.evaluate(() => { const s = document.querySelector('modux-archi-ide')!.shadowRoot!.querySelector('archi-shell')!;
    s.dispatchEvent(new CustomEvent('modux-command', { detail: { command: { kind: 'rename-element', type: 'use-case', id: 'list', name: 'BrowseOrders' } } })); });
  await box.locator('tbody').getByRole('button', { name: 'BrowseOrders' }).waitFor();
  await box.getByRole('button', { name: 'Close', exact: true }).click();
  await expect.poll(() => page.locator('modux-matrix').count()).toBe(0);
  expect(editor.errors).toEqual([]);
});
