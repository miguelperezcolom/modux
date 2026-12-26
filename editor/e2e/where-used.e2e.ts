/** «Where it is used»: what names an element, what it names and the views that show it; choosing one goes there. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('an element says where it is used, and each place can be gone to', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const sales = await editor.drop('Context', 'Sales', -200, -150);
  await editor.grow(sales, 300, 200);
  const pay = await editor.drop('Use case', 'PayOrder', -150, -60, sales);
  await editor.show(pay);
  const panel = editor.page.locator('archi-shell .props');
  await panel.getByRole('button', { name: 'Where it is used' }).click();
  await expect.poll(() => panel.locator('.analysis').innerText()).toMatch(/Views that show it 1[\s\S]*What uses it 1\s*Sales/);
  await panel.locator('.analysis .use', { hasText: 'Sales' }).click();
  await expect.poll(() => panel.locator('.analysis').innerText()).toMatch(/What it uses 1\s*PayOrder/);
  expect(editor.errors).toEqual([]);
});
