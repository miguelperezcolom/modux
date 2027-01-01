import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('navigates from an order to a nested owned collection in All fields', async () => {
  const editor = await browsing.open({ width: 1400, height: 850 });
  const { page, errors } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'aggregates/order.yaml': 'id: order\nname: Order\nmodelId: command\n',
      'entities/line.yaml': 'id: line\nname: Line\nmodelId: detail\nparentAggregateId: order\n',
      'entities/lot.yaml': 'id: lot\nname: Lot\nmodelId: stock\nparentAggregateId: order\n',
      'models/command.yaml': 'id: command\nname: Command\nfields: [{id: a, name: lines, entityId: line, collection: true}]\n',
      'models/detail.yaml': 'id: detail\nname: Detail\nfields: [{id: b, name: lots, entityId: lot, collection: true}]\n',
      'models/stock.yaml': 'id: stock\nname: Stock\n',
    }));
  });
  await page.reload();
  await editor.show('order');
  const panel = page.locator('modux-all-fields .shape');
  await panel.locator('summary').click();
  expect(await panel.textContent()).toContain('lines[].lots[]');
  await panel.getByRole('button', { name: 'Lot', exact: true }).click();
  await page.locator('modux-all-fields .head code', { hasText: /^lot$/ }).waitFor();
  expect(errors).toEqual([]);
  await page.close();
});
