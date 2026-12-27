import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('compares local synthetic observations without editing or exposing payloads', async () => {
  const editor = await browsing.open({ width: 1400, height: 849 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'workflows/checkout.yaml': `id: checkout
name: Checkout
steps:
- {id: reserve, name: Reserve, type: ACTION, completionEventName: Reserved, compensationUseCaseId: release}
- {id: approve, name: Approve, type: USER_TASK, dependsOnStepIds: [reserve]}
`,
    'domainEvents/reserved.yaml': 'id: reserved\nname: Reserved\nschemaVersion: 1\n',
  })));
  await page.reload();
  await page.locator('archi-shell .tree .row[data-id="checkout"]').click();
  const before = await editor.system();
  const panel = page.locator('modux-workflow-trace details');
  await panel.locator('summary').click();
  const importTrace = (events: unknown[]) => panel.locator('input').setInputFiles({
    name: 'fixture.json', mimeType: 'application/json',
    buffer: Buffer.from(JSON.stringify({ synthetic: true, workflowId: 'checkout', events })),
  });
  await expect.poll(() => panel.innerText()).toContain('No projection handler');
  expect(await panel.innerText()).toContain('Reserved · 1');
  const reserve = { stepId: 'reserve', status: 'COMPLETED', eventName: 'Reserved' };
  await importTrace([reserve, reserve, { stepId: 'approve', status: 'REJECTED' },
    { stepId: 'reserve', status: 'COMPENSATED' }]);
  await expect.poll(() => panel.innerText()).toContain('#2 reserve · Duplicate status');
  expect(await panel.locator('ol').innerText()).toContain('REJECTED');
  expect(await panel.locator('ol').innerText()).toContain('COMPENSATED');
  await importTrace([{ ...reserve, payload: 'hidden-value' }]);
  await expect.poll(() => panel.innerText()).toContain('Invalid synthetic trace');
  expect(await panel.innerText()).not.toContain('hidden-value');
  await panel.getByRole('button', { name: 'Clear' }).click();
  expect(await panel.locator('.warning').count()).toBe(0);
  expect(await editor.system()).toEqual(before);
  expect(editor.errors).toEqual([]);
});
