/** The changes since the last release: accepting one leaves its record next to the model, and then the version can be closed. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('what breaks is accepted with a reason, and then the version is closed', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.getByRole('button', { name: 'Changes', exact: true }).click();
  const box = page.locator('modux-changes .box');
  await expect.poll(() => box.innerText()).toMatch(/since 1\.0[\s\S]*field amount removed[\s\S]*Affects Billing \(Team B\)/);
  // nothing is accepted without saying why and who
  expect(await box.getByRole('button', { name: 'Accept 1' }).isDisabled()).toBe(true);
  await box.locator('form > textarea').fill('The total is worked out from the lines.');
  await box.locator('form input').fill('Team B, Ana');
  await box.locator('summary').click();
  await box.getByLabel('Data migration').fill('Recalculate from lines');
  await box.getByLabel('Deployment order').fill('Billing first');
  await box.getByLabel('Rollback procedure').fill('Restore the prior reader');
  await box.getByLabel('Verification evidence').fill('  staging/test-42  ');
  await box.getByRole('button', { name: 'Accept 1' }).click();
  await expect.poll(() => box.innerText()).toMatch(/accepted in the-total-is-worked-out-from-the-lines-\w+\.yaml/);
  expect((await editor.system()).changes[0]).toMatchObject({
    migration: 'Recalculate from lines', deployment: 'Billing first', rollback: 'Restore the prior reader',
    verificationEvidence: 'staging/test-42', approvedBy: ['Team B', 'Ana'],
  });
  await box.locator('form input').fill('2.0');
  await box.getByRole('button', { name: 'Close the version' }).click();
  await expect.poll(() => box.innerText()).toMatch(/since 2\.0[\s\S]*Nothing its consumers/);
  await box.getByRole('button', { name: 'Close', exact: true }).click();
  await expect.poll(() => page.locator('modux-changes').count()).toBe(0);
  expect(editor.errors).toEqual([]);
});

it('inspects separate ITIL decisions and historical deployments without editing acceptance fields', async () => {
  const editor = await browsing.open({ width: 1400, height: 850 });
  const { page } = editor;
  const target = { release: 'r1', revision: 'a'.repeat(40), serviceId: 'sales', environment: 'PROD', version: '1.3' };
  const generatedAt = '2025-03-01T10:00:00Z';
  const controls = Array.from({ length: 11 }, (_, i) => ({ ...target, changeId: 'CHG-' + i, record: 'record-' + i + '.yaml',
    type: 'NORMAL', risk: 'HIGH', activation: 'ROLLED_BACK', rollbackTo: 'r0', review: 'PIR-1', incidents: ['INC-' + i],
    authorization: { decision: 'DENIED', at: generatedAt, by: 'operator', reference: 'CAB-13' } }));
  const files = {
    'changes/itil.json': JSON.stringify({ schema: 'modux.itil/v1', changes: controls }),
    'changes/delivery-trace.json': JSON.stringify({
      schema: 'modux.delivery/v1', generatedAt, maxAgeSeconds: 86400, entries: [{
        ...target, status: 'OBSERVED', observedAt: '2025-03-01T09:00:00Z', versions: ['1.3'],
        changes: [{ record: controls[10].record, key: 'event Paid: payload: field amount removed',
          approvedBy: ['alex'], rolloutComplete: true }],
        review: { repository: 'demo/shop', pullRequest: 12, reviews: [{ login: 'Alex', reviewId: 55, submittedAt: generatedAt }] },
      }],
    }),
  };
  const store = () => page.evaluate(files => {
    const key = 'archi-harness-catalog';
    localStorage.setItem(key, JSON.stringify({ ...JSON.parse(localStorage.getItem(key) ?? '{}'), ...files }));
  }, files);
  await store();
  await page.getByRole('button', { name: 'Changes', exact: true }).click();
  const box = page.locator('modux-changes .box');
  const panel = box.locator('modux-itil');
  const toggle = () => panel.getByRole('button', { name: 'ITIL change control' }).click();
  const draft = box.locator('form > textarea');
  await draft.fill('Still drafting');
  await toggle();
  await expect.poll(() => panel.locator('article').count()).toBe(10);
  await panel.getByRole('button', { name: 'Next' }).click();
  await expect.poll(() => panel.locator('article').count()).toBe(1);
  const text = await panel.locator('article').innerText();
  for (const fragment of ['DENIED', 'CAB-13', 'ROLLED_BACK', 'r0', 'PIR-1', 'demo/shop #12',
    'OBSERVED', 'Observation predates the decision', 'Observation expired']) expect(text).toContain(fragment);
  await panel.getByRole('searchbox').fill('inc-4');
  await panel.getByText('No matching deployment evidence').waitFor();
  expect(await panel.locator('article').innerText()).toContain('CHG-4');
  await toggle();
  files['changes/delivery-trace.json'] = '{';
  await store();
  await toggle();
  await panel.getByText(/Cannot read delivery evidence/).waitFor();
  expect(await panel.locator('article').count()).toBe(10);
  await toggle();
  files['changes/itil.json'] = '{}';
  await store();
  await toggle();
  await panel.getByText(/Cannot read changes/).waitFor();
  expect(await draft.inputValue()).toBe('Still drafting');
  expect(await box.getByRole('button', { name: 'Accept 1' }).isDisabled()).toBe(true);
  expect(editor.errors).toEqual([]);
});
