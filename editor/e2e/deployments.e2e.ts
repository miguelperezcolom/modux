import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('reads the latest deployment snapshot without adding services to the diagram', async () => {
  const editor = await browsing.open({ width: 1440, height: 900 });
  const { page } = editor;
  const path = 'changes/deployments.json';
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'deployments/shop.yaml': 'id: shop\nenvironments: [{environment: DEV}]\n',
      'services/sales.yaml': 'id: sales\nname: Sales\n',
      'services/payment.yaml': 'id: payment\nname: Payments\n',
      'services/fulfillment.yaml': 'id: fulfillment\nname: Fulfillment\n',
    }));
  });
  await page.reload();
  const open = () => page.locator('[data-deployments]').click();
  const dialog = page.locator('modux-deployments dialog');
  await open();
  await dialog.getByText('No snapshot found.').waitFor();
  await page.keyboard.press('Escape');
  const target = (serviceId: string, environment: string, versions: string[], desired?: string) =>
    ({ serviceId, environment, desired, versions, observedAt: '2026-12-01T10:00:00Z', source: 'delivery' });
  const snapshot = JSON.stringify({ environments: ['STAGING', 'PROD'], deployments: [
    target('sales', 'DEV', ['1.4'], '1.4'), target('sales', 'STAGING', ['1.3'], '1.3'),
    target('sales', 'PROD', ['1.2', '1.3'], '1.3'), target('payment', 'DEV', ['2.1']),
    target('payment', 'STAGING', [], '2.1'), target('payment', 'PROD', ['2.0'], '2.1'),
    target('fulfillment', 'DEV', ['3.0'], '3.0'), target('fulfillment', 'PROD', ['2.9'], '2.9'),
  ] });
  await page.evaluate(({ path, snapshot }) => {
    const key = 'archi-harness-catalog';
    localStorage.setItem(key, JSON.stringify({ ...JSON.parse(localStorage.getItem(key)!), [path]: snapshot }));
  }, { path, snapshot });
  await open();
  await dialog.locator('table').waitFor();
  expect(await dialog.locator('thead th').allTextContents()).toEqual(['Service', 'DEV', 'STAGING', 'PROD']);
  const sales = dialog.getByRole('row').filter({ hasText: 'Sales' });
  expect(await sales.locator('strong').allTextContents()).toEqual(['MATCH', 'MATCH', 'MIXED']);
  expect(await sales.textContent()).toContain('1.2, 1.3');
  expect(await sales.textContent()).toContain('2026-12-01T10:00:00Z');
  expect(await sales.textContent()).toContain('delivery');
  expect(await dialog.locator('[data-status="UNKNOWN"]').count()).toBe(1);
  await dialog.getByRole('button', { name: 'Close' }).click();
  await dialog.waitFor({ state: 'hidden' });
  await page.evaluate(path => {
    const key = 'archi-harness-catalog';
    const catalog = JSON.parse(localStorage.getItem(key)!);
    catalog[path] = '{';
    localStorage.setItem(key, JSON.stringify(catalog));
  }, path);
  await open();
  await dialog.getByText('Cannot read the snapshot.', { exact: false }).waitFor();
  expect(await dialog.locator('table').count()).toBe(0);
  expect(editor.errors).toEqual([]);
});

it('follows changes through recorded reviews, expires evidence and isolates stale reports', async () => {
  const editor = await browsing.open({ width: 1400, height: 850 });
  const { page } = editor;
  const observedAt = '2026-03-01T10:00:00Z';
  const generatedAt = '2026-03-01T10:00:01Z';
  await page.clock.install({ time: new Date(generatedAt) });
  const target = { serviceId: 'sales', environment: 'PROD', versions: ['1.2'], source: 'delivery', observedAt };
  const entry = {
    ...target, version: '1.2', release: 'r1', revision: 'a'.repeat(40), status: 'OBSERVED',
    changes: Array.from({ length: 42 }, (_, i) => ({ record: 'CHG-' + i + '.yaml', key: 'service Sales: removed ' + i,
      approvedBy: ['alex'], rolloutComplete: i !== 41 })),
    review: { repository: 'demo/shop', pullRequest: 12, reviews: [{ login: 'Alex', reviewId: 55, submittedAt: generatedAt }] },
  };
  const catalog = {
    'services/sales.yaml': 'id: sales\nname: Sales\n',
    'changes/deployments.json': JSON.stringify({ environments: ['PROD'], deployments: [target] }),
    'changes/delivery-trace.json': JSON.stringify({ schema: 'modux.delivery/v1', generatedAt, maxAgeSeconds: 60, entries: [entry] }),
  };
  const store = () => page.evaluate(files => localStorage.setItem('archi-harness-catalog', JSON.stringify(files)), catalog);
  await store();
  await page.reload();
  const open = () => page.locator('[data-deployments]').click();
  const dialog = page.locator('modux-deployments dialog');
  await open();
  await dialog.getByRole('button', { name: 'Trace changes' }).click();
  const rows = dialog.locator('[data-trace] tbody tr');
  await expect.poll(() => rows.count()).toBe(20);
  await dialog.getByRole('button', { name: 'Next' }).click();
  expect(await rows.first().innerText()).toContain('CHG-20');
  await dialog.getByRole('searchbox').fill('chg-41');
  await expect.poll(() => rows.count()).toBe(1);
  expect(await rows.innerText()).toContain('Rollout fields incomplete');
  expect(await rows.innerText()).toContain('Observation predates a review');
  expect(await rows.innerText()).toContain('OBSERVED');
  await rows.getByText('demo/shop #12').click();
  expect(await rows.innerText()).toContain('Alex · #55');
  await page.clock.fastForward(61_000);
  await rows.getByText('STALE').waitFor();
  await dialog.getByRole('button', { name: 'Back to matrix' }).click();
  await dialog.getByText('RUNNING').waitFor();
  await page.keyboard.press('Escape');
  await dialog.waitFor({ state: 'hidden' });
  catalog['changes/deployments.json'] = JSON.stringify({ environments: ['PROD'], deployments: [{ ...target, versions: ['2'] }] });
  await store();
  await open();
  await dialog.getByText(/Cannot reconcile/).waitFor();
  await dialog.getByText('RUNNING').waitFor();
  expect(await dialog.getByRole('button', { name: 'Trace changes' }).count()).toBe(0);
  expect(editor.errors).toEqual([]);
});
