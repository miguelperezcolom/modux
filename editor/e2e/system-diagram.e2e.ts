import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('adds only selected families to the current view and saves each member once', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'useCases/pay.yaml': 'id: pay\nname: PayOrder\n',
      'services/sales.yaml': 'id: sales\nname: Sales\ndatabase: salesdb\n',
      'subscriptions/updates.yaml': 'id: updates\nname: Updates\ntopicName: order.events\n',
      'aggregates/order.yaml': 'id: order\nname: Order\n',
      'aggregates/item.yaml': 'id: item\nname: Item\n',
      'projections/totals.yaml': 'id: totals\nname: Totals\n',
      'uiAdapters/shop.yaml': 'id: shop\nname: Shop\n',
    }));
    localStorage.setItem('archi-harness-view',
      'viewId: checkout\nname: Checkout\nmemberIds: [pay]\ngeometry: {nodes: {pay: {x: 200, y: 200}}, edges: {}}\n');
  });
  await page.reload();
  const shell = page.locator('archi-shell');
  const dialog = shell.locator('dialog#system-diagram');
  const node = (id: string) => shell.locator(`g[data-node-id="${id}"]`);
  const open = async () => {
    await shell.locator('button[data-system-diagram]').click();
    await dialog.waitFor();
    expect(await dialog.locator('input:checked').count()).toBe(0);
    expect(await dialog.locator('button[data-add-diagram]').isDisabled()).toBe(true);
  };
  const add = async (...families: string[]) => {
    for (const kind of families) await dialog.locator(`input[value="${kind}"]`).check();
    await dialog.locator('button[data-add-diagram]').click();
    await dialog.waitFor({ state: 'hidden' });
  };
  const saved = async (ids: string[]) => {
    for (const id of ids) await node(id).waitFor();
    await editor.system(); // flush the host's pending changes
    expect((await editor.view()).memberIds.sort()).toEqual([...ids].sort());
  };

  await node('pay').waitFor();
  await open();
  await dialog.locator('[data-viewpoint="operations"]').click();
  expect(await dialog.locator('input:checked').count()).toBe(3);
  await dialog.locator('[data-remember]').click();
  await dialog.locator('[data-viewpoint="clear"]').click();
  expect(await dialog.locator('input:checked').count()).toBe(0);
  await dialog.locator('[data-viewpoint="favorite"]').click();
  await add('subscription');
  const initial = ['pay', 'sales', 'updates', 'infra:database:salesdb', 'infra:topic:order.events'];
  await saved(initial);
  expect(await node('totals').count()).toBe(0);
  expect(await node('shop').count()).toBe(0);

  await page.reload();
  await saved(initial);
  await open();
  for (const kind of ['deployment', 'database', 'topic', 'subscription']) {
    expect(await dialog.locator(`input[value="${kind}"]`).count()).toBe(0);
  }
  await dialog.locator('[data-viewpoint="favorite"]').click();
  expect(await dialog.locator('input:checked').count()).toBe(0);
  await dialog.locator('[data-viewpoint="domain"]').click();
  expect(await dialog.locator('input:checked').count()).toBe(2);
  await add('ui-app');
  const expanded = [...initial, 'totals', 'shop', 'item', 'order'];
  await saved(expanded);
  await page.reload();
  await saved(expanded);
  expect(editor.errors).toEqual([]);
});
