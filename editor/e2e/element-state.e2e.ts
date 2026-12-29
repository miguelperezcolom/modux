/** The state of an element: what is planned is drawn apart, and what is on its way out is crossed out. */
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
  const props = editor.page.locator('archi-shell .props'), state = props.locator('[data-state]');
  const look = async (id: string) => {
    await editor.page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
    await props.locator('.tabs button').first().click();
  };
  const dashed = () => editor.page.locator('modux-canvas [stroke-dasharray="6 4"]').count();
  const before = await dashed();

  await look(loyalty);
  await state.selectOption('FUTURE');
  await expect.poll(dashed).toBe(before + 2);
  await look(earn);
  expect([await state.inputValue(), await state.isDisabled()]).toEqual(['FUTURE', true]);
  await look(pay);
  expect(await state.inputValue()).toBe('');
  await state.selectOption('DEPRECATED');
  await expect.poll(() => editor.page.locator('modux-canvas text[text-decoration=line-through]').allTextContents().then((all) => all.map((x) => x.trim()))).toEqual(['PayOrder']);
  // until when, and it is on its way out for as long as it has a day
  const until = props.locator('[data-sunset]');
  await until.fill('2027-06-30');
  await expect.poll(async () => (await editor.system()).useCases.map((u) => u.sunsetDate).filter(Boolean)).toEqual(['2027-06-30']);
  mkdirSync('e2e/.out', { recursive: true });
  await editor.page.screenshot({ path: 'e2e/.out/planned.png' });
  let model = await editor.system();
  expect(model.boundedContexts.find((c) => c.id === loyalty)!.state).toBe('FUTURE');
  expect(model.useCases.map((u) => u.state)).toEqual(expect.arrayContaining([undefined, 'DEPRECATED']));

  await state.selectOption('');
  expect(await until.count()).toBe(0);
  expect((await editor.system()).useCases.some((u) => 'sunsetDate' in u || 'state' in u)).toBe(false);

  await look(loyalty);
  await state.selectOption('');
  await expect.poll(dashed).toBe(before);
  model = await editor.system();
  expect('state' in model.boundedContexts.find((c) => c.id === loyalty)!).toBe(false);
  expect(editor.errors).toEqual([]);
});
