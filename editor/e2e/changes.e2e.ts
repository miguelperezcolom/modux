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
