/** A scenario says what it talks about: events, aggregates and rules of the model, with example values. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('a scenario is written by choosing the elements, and they know where they are used', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'models/m-in.yaml': 'id: m-in\nname: PayCommand\nfields:\n- {id: f1, name: orderId, basicType: true, type: string}\n',
    'models/m-paid.yaml': 'id: m-paid\nname: PaidPayload\nfields:\n- {id: f2, name: total, basicType: true, type: money}\n',
    'useCases/uc-pay.yaml': 'id: uc-pay\nname: Pay\ninputModelId: m-in\n',
    'domainEvents/ev-paid.yaml': 'id: ev-paid\nname: Paid\nmodelId: m-paid\n',
    'aggregates/agg.yaml': 'id: agg\nname: Order\ninvariants:\n- {id: once, name: PaidOnlyOnce}\n',
    'boundedContexts/bc.yaml': 'id: bc\nname: Sales\nuseCaseIds: [uc-pay]\ndomainEventIds: [ev-paid]\naggregateIds: [agg]\n',
  })));
  await page.reload();
  await page.locator('archi-shell .row.child[data-id="uc-pay"]').click();
  const panel = page.locator('archi-shell .props');
  await panel.getByRole('button', { name: '+ scenario' }).click();
  await panel.getByLabel('Given', { exact: true }).selectOption({ label: 'Order' });
  const when = panel.getByLabel('When, with', { exact: true });
  expect(await when.getAttribute('placeholder')).toBe('orderId=');
  await when.fill('orderId = 7');
  await when.blur();
  await panel.getByLabel('Then', { exact: true }).selectOption({ label: 'Paid' });
  await panel.getByLabel('Then Paid').fill('total=10.00');
  await panel.getByLabel('Then Paid').blur();
  await panel.getByLabel('Then', { exact: true }).selectOption({ label: 'PaidOnlyOnce' });

  const scenario = async () => ((await editor.system()).useCases.find((u) => u.id === 'uc-pay')!.scenarios as Record<string, unknown>[])[0];
  await expect.poll(scenario).toMatchObject({
    given: [{ aggregateId: 'agg' }], when: { orderId: '7' }, then: [{ eventId: 'ev-paid', values: { total: '10.00' } }, { invariantId: 'once' }],
  });
  await panel.getByTitle('Remove PaidOnlyOnce').click();
  await expect.poll(async () => ((await scenario()).then as unknown[]).length).toBe(1);

  await page.locator('archi-shell .row.child[data-id="ev-paid"]').click();
  await panel.getByRole('button', { name: 'Where it is used' }).click();
  await expect.poll(() => panel.locator('.analysis').innerText()).toMatch(/Pay/);
  expect(editor.errors).toEqual([]);
});
