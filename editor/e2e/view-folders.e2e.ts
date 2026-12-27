import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('opens an exact path among namesakes and creates a view below the views folder', async () => {
  const { page, errors } = await browsing.open({ width: 1440, height: 900 });
  await page.evaluate(() => {
    const host = globalThis as unknown as { moduxBridge: (request: Record<string, unknown>) => Promise<unknown> };
    const previous = host.moduxBridge;
    host.moduxBridge = async (request) => {
      if (request.op === 'listViews') return ['03-dt', '01-af', '02-hla'].map((stage) => {
        const file = `views/sales/orders/${stage}/overview.modux-view.yaml`;
        return { path: '/project/' + file, file, content: `viewId: ${stage}\nname: Overview\n` };
      });
      if (request.op === 'openView' || request.op === 'createView') {
        if (request.name === '../escape') throw new Error('Invalid folder');
        sessionStorage.setItem('navigation', JSON.stringify(request));
        return null;
      }
      return previous(request);
    };
  });
  const button = page.locator('archi-shell .toolbar').getByRole('button', { name: 'Views', exact: true });
  const dialog = page.getByRole('dialog', { name: 'Views' });
  const navigation = () => page.evaluate(() => JSON.parse(sessionStorage.getItem('navigation') ?? '{}'));
  await button.click();
  const files = dialog.locator('[data-view-file]');
  await files.nth(2).waitFor();
  expect(await files.first().getAttribute('data-view-file')).toContain('/01-af/');
  await dialog.getByLabel('Search by name or folder').fill('02-HLA');
  expect(await files.count()).toBe(1);
  await files.first().click();
  expect(await navigation()).toEqual({ op: 'openView', path: '/project/views/sales/orders/02-hla/overview.modux-view.yaml' });
  await button.click();
  const name = dialog.getByLabel('View path and name');
  await name.fill('../escape');
  await name.press('Enter');
  await dialog.getByRole('alert').waitFor();
  await name.fill('sales/orders/03-dt/Sequence');
  await dialog.getByText('New view', { exact: true }).click();
  await dialog.waitFor({ state: 'hidden' });
  expect(await navigation()).toEqual({ op: 'createView', name: 'sales/orders/03-dt/Sequence',
    viewId: expect.stringMatching(/^[0-9a-f-]{36}$/), memberIds: [] });
  expect(errors).toEqual([]);
  await page.close();
});
