/** Planned: what is not there yet is ticked in the properties, and drawn apart from the rest. */
import { mkdirSync } from 'node:fs';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('an element is planned, with what it holds, until somebody says it is there', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const loyalty = await editor.drop('Context', 'Loyalty', -250, -150);
  await editor.grow(loyalty, 200, 120);
  const earn = await editor.drop('Use case', 'EarnPoints', -190, -60, loyalty);
  const pay = await editor.drop('Use case', 'PayOrder', -250, 200);
  const props = editor.page.locator('archi-shell .props'), tick = props.locator('[data-future]');
  const look = async (id: string) => {
    await editor.page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
    await props.locator('.tabs button').first().click();
  };
  const dashed = () => editor.page.locator('modux-canvas [stroke-dasharray="6 4"]').count();
  const before = await dashed();

  await look(loyalty);
  await tick.check();
  await expect.poll(dashed).toBe(before + 2);
  await look(earn);
  expect([await tick.isChecked(), await tick.isDisabled()]).toEqual([true, true]);
  await look(pay);
  expect(await tick.isChecked()).toBe(false);
  mkdirSync('e2e/.out', { recursive: true });
  await editor.page.screenshot({ path: 'e2e/.out/planned.png' });
  let model = await editor.system();
  expect(model.boundedContexts.find((c) => c.id === loyalty)!.state).toBe('FUTURE');
  expect(model.useCases.every((u) => !('state' in u))).toBe(true);

  await look(loyalty);
  await tick.uncheck();
  await expect.poll(dashed).toBe(before);
  model = await editor.system();
  expect('state' in model.boundedContexts.find((c) => c.id === loyalty)!).toBe(false);
  expect(editor.errors).toEqual([]);
});
