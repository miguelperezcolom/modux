/** Event Modeling, worked out from the model: the slices in order, and on top the fields that come from nowhere. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('tells the system in order, shows what has no origin, and goes to each element', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'boundedContexts/sales.yaml': 'id: sales\nname: Sales\nuseCaseIds: [uc-pay]\ndomainEventIds: [paid]\nreadModelIds: [orders]\n',
    'boundedContexts/stock.yaml': 'id: stock\nname: Stock\nuseCaseIds: [uc-ship]\ndomainEventIds: [shipped, lost]\n',
    'models/m-command.yaml': 'id: m-command\nname: PayCommand\nfields:\n- {id: f1, name: orderId, basicType: true, type: string}\n',
    'useCases/uc-pay.yaml': 'id: uc-pay\nname: Pay\ninputModelId: m-command\nsteps: [{id: s1, domainEventId: paid}]\n',
    'useCases/uc-ship.yaml': 'id: uc-ship\nname: Ship\nsteps: [{id: s2, domainEventId: shipped}]\n',
    'domainEvents/paid.yaml': 'id: paid\nname: Paid\n', 'domainEvents/shipped.yaml': 'id: shipped\nname: Shipped\n', 'domainEvents/lost.yaml': 'id: lost\nname: Lost\n',
    'subscriptions/on.yaml': 'id: on\nname: OnPaid\neventName: Paid\nactions: [{id: a, useCaseId: uc-ship}]\n',
    'readModels/orders.yaml': 'id: orders\nname: Orders\n',
    'projections/p.yaml': 'id: p\nname: P\nreadModelId: orders\nhandlers: [{id: h, domainEventId: paid}]\n',
    'roles/clerk.yaml': 'id: clerk\nname: Clerk\nallowedUseCaseIds: [uc-pay]\n',
  })));
  await page.reload();
  await page.getByRole('button', { name: 'Event Modeling', exact: true }).click();
  const box = page.locator('modux-timeline .box');
  const does = () => box.locator('tr').nth(1).locator('td b').allInnerTexts();
  await expect.poll(does).toEqual(['Pay', 'Ship', 'Orders']);
  expect(await box.locator('tr').nth(0).innerText()).toMatch(/Clerk[\s\S]*OnPaid[\s\S]*when Paid[\s\S]*nobody in the model/);
  expect(await box.locator('th').allInnerTexts()).toEqual(['Who or what starts it', 'What is asked for or looked at', 'Events · Sales', 'Events · Stock']);
  expect(await box.innerText()).toMatch(/Events that nothing leaves or hears: Lost/);

  await box.getByRole('button', { name: 'Check the fields' }).click();
  await expect.poll(() => box.locator('tr').nth(1).locator('td').first().innerText()).toMatch(/Nothing gives a value to total of the event Paid/);
  expect(await page.locator('modux-findings').count()).toBe(0);
  if (process.env.SHOT) await page.screenshot({ path: process.env.SHOT });

  await box.getByRole('button', { name: /^Ship / }).click();
  await expect.poll(() => page.locator('archi-shell .row.child.sel').innerText()).toMatch(/Ship/);
  await box.getByLabel('Context').selectOption('stock');
  await expect.poll(does).toEqual(['Ship']);
  await box.getByLabel('Context').selectOption('');

  // to correct it, where everything the check found is; back here, it says so
  await box.getByRole('button', { name: 'See and fix' }).click();
  await page.locator('modux-findings').getByRole('button', { name: 'Add total to PayCommand' }).click();
  await page.locator('archi-shell').getByRole('button', { name: 'Event Modeling', exact: true }).click();
  await expect.poll(() => box.locator('tr').nth(1).innerText()).toMatch(/orderId, total/);
  await box.getByRole('button', { name: 'Check the fields' }).click();
  await expect.poll(() => box.innerText()).toMatch(/Fields with no origin: 0/);
  await box.getByRole('button', { name: 'Close', exact: true }).click();
  await expect.poll(() => page.locator('modux-timeline, modux-findings').count()).toBe(0);
  expect(editor.errors).toEqual([]);
});
