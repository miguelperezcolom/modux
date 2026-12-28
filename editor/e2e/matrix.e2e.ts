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

  await page.evaluate(() => {
    const shell = document.querySelector('modux-archi-ide')!.shadowRoot!.querySelector('archi-shell')!;
    shell.dispatchEvent(new CustomEvent('modux-command', { detail: { command: {
      kind: 'add-reference', type: 'requirements', id: 'receipt', field: 'resolvedByIds', value: 'list',
    } } }));
  });
  await box.getByRole('button', { name: 'Receipt × ListOrders' }).waitFor();
  expect(await box.locator('th.none').count()).toBe(0);
  expect(await box.innerText()).toContain('Every row and every column has something');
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

it('bounds both axes and finds links and global gaps beyond the first window', async () => {
  const editor = await browsing.open({ width: 1366, height: 768 });
  const { page, errors } = editor;
  await page.evaluate(() => {
    const catalog: Record<string, string> = {};
    for (let i = 0; i < 1000; i++) {
      const n = String(i).padStart(4, '0');
      catalog['requirements/r' + n + '.yaml'] = JSON.stringify({
        id: 'r' + n, name: 'Réserve ' + n, resolvedByIds: i ? ['u' + n] : [],
      });
      catalog['useCases/u' + n + '.yaml'] = JSON.stringify({ id: 'u' + n, name: 'Book ' + n });
    }
    localStorage.setItem('archi-harness-catalog', JSON.stringify(catalog));
  });
  await page.reload();
  await page.getByRole('button', { name: 'Matrix', exact: true }).click({ timeout: 30000 });
  const box = page.locator('modux-matrix .box');
  await box.locator('td').first().waitFor();
  expect(await box.locator('td').count()).toBe(40 * 32);
  await box.getByRole('button', { name: 'Next row page' }).click();
  await box.getByRole('button', { name: 'Next column page' }).click();
  await box.getByRole('button', { name: 'Réserve 0040 × Book 0040' }).waitFor();
  const row = box.getByRole('searchbox', { name: 'Find row' });
  const column = box.getByRole('searchbox', { name: 'Find column' });
  await row.fill('reserve 0999');
  const related = box.getByLabel('Linked matches only');
  await related.check();
  expect(await box.locator('td').count()).toBe(1);
  expect(await box.locator('thead th').last().innerText()).toBe('Book 0999');
  await related.uncheck();
  await column.fill('u0999');
  await box.getByRole('button', { name: 'Réserve 0999 × Book 0999' }).click();
  await expect.poll(() => page.locator('archi-shell .row.child.sel').innerText()).toMatch(/0999/);
  // Editing search text must never delete the catalog selection behind the matrix.
  const before = await editor.system();
  await row.press('End');
  await row.press('Backspace');
  expect(await row.inputValue()).toBe('reserve 099');
  await row.press('Home');
  await row.press('Delete');
  expect(await row.inputValue()).toBe('eserve 099');
  expect(await editor.system()).toEqual(before);
  await column.fill('missing');
  await box.getByText('No matches', { exact: true }).waitFor();
  await row.fill('');
  await box.getByRole('checkbox').first().check();
  expect(await box.locator('tbody th').allInnerTexts()).toEqual(['Réserve 0000']);
  await box.getByRole('button', { name: 'Clear filters' }).click();
  expect(await box.locator('td').count()).toBe(1280);
  expect(await row.inputValue()).toBe('');
  expect(errors).toEqual([]);
});
