/** What the IDE and the page tell each other. The IDE keeps Ctrl+C and Ctrl+V for a text field only if the editor says that one has the focus. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('the IDE knows that a text field has the focus, also when it comes from something else in the same panel', async () => {
  const editor = await browsing.open({ width: 1500, height: 950 }), { page } = editor;
  await page.evaluate(() => {
    const w = window as unknown as { moduxBridge(r: { op: string; value?: unknown }): unknown; told?: unknown }, bridge = w.moduxBridge;
    w.moduxBridge = (r) => { if (r.op === 'setTextFocus') w.told = r.value; return bridge(r); };
  });
  const told = () => page.evaluate(() => (window as unknown as { told?: unknown }).told);
  await page.locator('select.newany').selectOption('functionalAnalyses');
  const panel = page.locator('archi-shell .props'), name = panel.locator('.form input').first(), use = panel.getByLabel('+ new use case: its name', { exact: true });
  await name.fill('Tool library'); await name.press('Enter');
  // the list of types is in the same shadow root: going from it to a field, the document hears of no focus
  await page.locator('select.newany').focus(); await expect.poll(told).toBe(false);
  for (const field of [use, name, use]) { await field.click(); await expect.poll(told).toBe(true); }
  await use.press('Shift+Tab'); await page.waitForTimeout(50); expect(await told()).toBe(true);
  await page.locator('select.newany').focus(); await page.keyboard.press('Shift');
  await expect.poll(told).toBe(false);
  // Search Everywhere of the IDE asks for an element by its id
  const row = page.locator('archi-shell .tree .row[data-id]', { hasText: 'Tool library' }).first(), id = (await row.getAttribute('data-id'))!;
  await page.locator('select.newany').selectOption('workshops');
  await expect.poll(() => row.getAttribute('class')).not.toContain('sel');
  await page.evaluate((e) => (window as unknown as { __moduxShow(id: string): void }).__moduxShow(e), id);
  await expect.poll(() => row.getAttribute('class')).toContain('sel');
  // what becomes classes can go to them; a document cannot
  const code = page.locator('archi-shell .whereabouts .code');
  expect(await code.count()).toBe(0);
  await page.evaluate(() => {
    const w = window as unknown as { moduxBridge(r: { op: string; type?: string }): unknown; asked?: string }, bridge = w.moduxBridge;
    w.moduxBridge = (r) => { if (r.op === 'openCode') w.asked = r.type; return bridge(r); };
  });
  await page.locator('select.newany').selectOption('aggregates');
  await panel.getByRole('button', { name: 'Main', exact: true }).click();
  await code.click();
  await expect.poll(() => page.evaluate(() => (window as unknown as { asked?: string }).asked)).toBe('aggregates');
  expect(editor.errors).toEqual([]);
});
