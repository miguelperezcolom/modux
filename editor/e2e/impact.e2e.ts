import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('follows a change path outside the open view and opens a scenario on its use case', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'domainEvents/paid.yaml': 'id: paid\nname: Paid\n',
    'integrationEvents/wire.yaml': 'id: wire\nname: OrderPaid\nsourceDomainEventId: paid\ntopicName: payments\n',
    'useCases/pay.yaml': 'id: pay\nname: Pay\nscenarios:\n- id: ok\n  name: Happy path\n  then: [{eventId: paid}]\n',
    'boundedContexts/bc.yaml': 'id: bc\nname: Sales\nuseCaseIds: [pay]\ndomainEventIds: [paid]\n',
  })));
  await page.reload();
  await page.locator('archi-shell .row.child[data-id="paid"]').click();
  const panel = page.locator('archi-shell .props');
  await panel.getByRole('button', { name: 'Where it is used' }).click();
  const impact = panel.locator('modux-impact');
  await impact.locator('.directed summary').click();
  await impact.getByRole('button', { name: /payments/ }).click();
  await expect.poll(() => impact.locator('ol').innerText()).toMatch(/Paid[\s\S]*OrderPaid[\s\S]*payments/);
  await impact.locator('ol button[title=wire]').click();
  await expect.poll(() => impact.locator('.checks summary').innerText()).toContain('0');
  await page.locator('archi-shell .row.child[data-id="paid"]').click();
  await impact.locator('.checks summary').click();
  await impact.getByRole('button', { name: /Happy path/ }).click();
  await panel.getByRole('button', { name: '+ scenario' }).waitFor();
  expect(editor.errors).toEqual([]);
});
