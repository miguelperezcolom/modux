import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('creates an analysis and reviews separate human and system contracts before saving', async () => {
  const editor = await browsing.open({ width: 1400, height: 849 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'projects/shop.yaml': 'id: shop\nname: Shop\npackageName: org.example.shop\noutputPath: generated\n',
  })));
  await page.reload();
  const open = page.getByRole('button', { name: 'Design review', exact: true });
  await open.click();
  const dialog = page.getByRole('dialog', { name: 'Design review' });
  const field = (name: string) => {
    const row = /^(.*)([0-2])$/.exec(name);
    return row ? dialog.locator('fieldset').nth(Number(row[2])).locator('[name^="' + row[1] + '"]')
      : dialog.locator('[name="' + name + '"]');
  };
  const press = (name: string) => dialog.getByRole('button', { name, exact: true }).click();
  await field('name').fill('Seat sales');
  await field('objective').fill('Sell or release seats');
  await field('rows').fill('S01 | Sell | Sell a seat\nS02 | Expire | Release it\nS03 | Renew | Extend the hold');
  await press('Preview');
  await press('Apply');
  await field('result').fill('status');
  await field('scope').fill('propertyId');
  await field('event').fill('Changed');
  for (const i of [0,1,2]) {
    await field('service'+i).fill(i ? 'Timers' : 'Sales');
    await field('port'+i).fill(i ? '8101' : '8100');
    await field('context'+i).fill(i ? 'Holds' : 'Orders');
    await field('role'+i).fill(i ? 'Scheduler' : 'Seller');
    await field('fields'+i).fill('units:integer');
  }
  await field('exposure0').selectOption('screen');
  await field('exposure1').selectOption('rest');
  await field('fields1').fill('units:long');
  await press('Preview');
  expect(await dialog.getByRole('alert').textContent()).toContain('units:long');
  await field('fields1').fill('units:integer');
  await press('Preview');
  expect(await dialog.locator('article').textContent()).toContain('POST /v1/holds/expire');
  await press('Apply');
  await dialog.waitFor({ state: 'hidden' });
  const saved = await editor.system();
  expect(saved.services).toHaveLength(2);
  expect(saved.roles).toHaveLength(2);
  expect(saved.pages[0].type).toBe('FORM');
  expect(saved.useCases.filter(c => c.exposedAsUi).map(c => c.name)).toEqual(['Sell']);
  expect(saved.useCases.find(c => c.name === 'Expire')?.restPath).toBe('/holds/expire');
  await editor.leave('design-review');
  expect(editor.errors).toEqual([]);
});
