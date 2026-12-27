import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('edits a gateway policy, saves it and exports only reviewed fields after reopening', async () => {
  const editor = await browsing.open({ width: 1400, height: 850 });
  const { page, errors } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'gateways/gw.yaml': 'id: gw\nname: Booking\nbaseUrl: https://private.invalid\n',
  })));
  await page.reload();
  const select = () => page.locator('archi-shell .tree .row[data-id="gw"]').click();
  await select();
  const data = { integrationId: 'booking', source: 'CRS', target: 'PMS', version: 'v1', sloMs: 200, owner: 'Support', runbook: 'OPS/Booking' };
  const slo = page.locator('#policy-sloMs');
  for (const [name, value] of Object.entries(data)) await page.locator('#policy-' + name).fill(String(value));
  await slo.fill('0');
  const apply = page.getByRole('button', { name: 'Apply policy' });
  await apply.click();
  expect(await page.locator('output[role="alert"]').textContent()).toContain('sloMs');
  await slo.fill('200');
  await apply.click();
  const preview = page.getByLabel('Integration policies JSON');
  await preview.waitFor();
  expect((await editor.system()).gateways[0]).toMatchObject({ baseUrl: 'https://private.invalid', integrationPolicy: data });
  await page.reload();
  await select();
  const { integrationId, ...rest } = data;
  expect(JSON.parse(await preview.inputValue())).toEqual([{ id: integrationId, ...rest }]);
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Export JSON' }).click();
  expect((await download).suggestedFilename()).toBe('integration-policies.json');
  await page.getByRole('button', { name: 'Remove policy' }).click();
  expect((await editor.system()).gateways[0]).not.toHaveProperty('integrationPolicy');
  expect(errors).toEqual([]);
  await page.close();
});
