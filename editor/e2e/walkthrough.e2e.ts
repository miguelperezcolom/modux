import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('walks a workflow, opens linked elements and reviews a process gap without changing the catalog', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'useCases/pay.yaml': 'id: pay\nname: PayOrder\n',
    'roles/manager.yaml': 'id: manager\nname: Manager\n',
    'workflows/checkout.yaml': `id: checkout
name: Checkout
triggerEvent: OrderPlaced
completionEventName: OrderPaid
steps:
- {id: charge, name: Charge, type: ACTION, targetUseCaseId: pay, dependsOnStepIds: [approve]}
- {id: approve, name: Approve, type: USER_TASK, roleId: manager, deadline: PT2H}
`,
    'processes/returns.yaml': `id: returns
name: Returns
steps:
- {id: inspect, name: Inspect, type: AUTOMATED}
`,
  })));
  await page.reload();
  const panel = page.locator('modux-walkthrough');
  const select = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
  const button = (name: string) => panel.getByRole('button', { name });
  await select('checkout');
  const before = await editor.system();
  expect(await panel.locator('section').innerText()).toContain('The Manager role handles this task.');
  expect(await panel.locator('section').innerText()).toContain('PT2H');
  expect(await button('Previous').isDisabled()).toBe(true);
  await button('Next').click();
  expect(await panel.locator('section').innerText()).toContain('Wait for these steps to finish: Approve.');
  expect(await panel.locator('section').innerText()).toContain('OrderPaid');
  expect(await button('Next').isDisabled()).toBe(true);
  await button('Previous').click();
  await panel.getByRole('combobox').selectOption({ index: 1 });
  await button('PayOrder').click();
  const selected = page.locator('modux-all-fields .head code');
  await expect.poll(() => selected.textContent()).toBe('pay');
  await select('returns');
  await page.locator('archi-shell .props .tabs').getByRole('button', { name: 'Main' }).click();
  expect(await panel.locator('section').innerText()).toContain('No use case is linked');
  await button('Edit steps').click();
  await expect.poll(() => selected.textContent()).toBe('returns');
  expect(await editor.system()).toEqual(before);
  expect(editor.errors).toEqual([]);
});
