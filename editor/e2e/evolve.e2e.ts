import { expect, it } from 'vitest';
import { Browsing } from './editor.js';

it('analyzes a filtered requirement, invalidates a preview and stages a proposal only on Apply', async () => {
  const b = await Browsing.start();
  try {
    const editor = await b.open({ width: 1100, height: 780 });
    const { page } = editor;
    await page.evaluate(() => {
      const catalog = Object.fromEntries(Array.from({ length: 75 }, (_, i) =>
        ['requirements/r'+i+'.yaml', JSON.stringify({ id: 'r'+i, name: 'Refund '+i, criterion: 'One receipt' })]));
      catalog['projects/shop.yaml'] = 'id: shop\nname: Shop\npackageName: org.example.shop\noutputPath: generated\n';
      localStorage.setItem('archi-harness-catalog', JSON.stringify(catalog));
    });
    await page.reload();
    const dialog = page.getByRole('dialog', { name: 'Evolve' });
    const click = (name: string) => page.getByRole('button', { name, exact:true }).click();
    const field = (name: string) => dialog.locator('[name="'+name+'"]');
    const analyze = async () => {
      await click('Evolve');
      await dialog.getByRole('searchbox').fill('r74');
      await field('target').selectOption('r74');
      await field('intent').selectOption('sensitive');
      await field('goal').fill('Avoid repeated refunds');
      await click('Analyze');
      expect(await dialog.innerText()).toContain('CRITICAL');
    };
    await analyze();
    await field('edit').fill('Keep the original receipt');
    await click('Preview');
    await dialog.locator('article').waitFor();
    await field('edit').fill('One refund per key');
    expect(await dialog.locator('article').count()).toBe(0);
    await dialog.locator('summary').last().click();
    await field('name').fill('Refund retries');
    await field('decision').fill('Reuse the key');
    await field('rationale').fill('A receipt may be lost');
    await click('Preview');
    expect(await dialog.locator('article').innerText()).toContain('One refund per key');
    const criterion = async () => (await editor.system()).requirements.find(r => r.id === 'r74')?.criterion;
    expect(await criterion()).toBe('One receipt');
    await click('Apply');
    await dialog.waitFor({ state:'hidden' });
    expect(await criterion()).toBe('One refund per key');
    await analyze();
    expect(await dialog.innerText()).toContain('Refund retries');
    await page.keyboard.press('Escape');
    await dialog.waitFor({ state:'hidden' });
    const travel = (direction: string) => page.evaluate(d => {
      const ide = document.querySelector('modux-archi-ide') as unknown as { travel(d: string): void };
      ide.travel(d);
    }, direction);
    await travel('undo');
    await expect.poll(criterion).toBe('One receipt');
    await travel('redo');
    await expect.poll(criterion).toBe('One refund per key');
    await analyze();
    await field('edit').fill('Stale proposal');
    await dialog.locator('summary').last().click();
    await field('name').fill('Proposed recovery');
    await field('decision').fill('Recover by key');
    await field('rationale').fill('Lost response');
    await page.evaluate(() => (window as unknown as { __moduxUndo(): void }).__moduxUndo());
    expect(await criterion()).toBe('One refund per key');
    await click('Preview');
    await travel('undo');
    await expect.poll(criterion).toBe('One receipt');
    await click('Apply');
    expect(await dialog.getByRole('alert').innerText()).toContain('Catalog changed');
    expect(await criterion()).toBe('One receipt');
    await click('Analyze again');
    await page.keyboard.press('Escape');
    await page.keyboard.press('Escape');
    expect(await dialog.isVisible()).toBe(true);
    await click('Keep editing');
    expect(await field('edit').inputValue()).toBe('Stale proposal');
    expect(await dialog.innerText()).toContain('Catalog value · One receipt');
    expect(await field('decision').inputValue()).toBe('Recover by key');
    await click('Preview');
    const diff = await dialog.locator('article').innerText();
    expect(diff).toContain('One receipt');
    expect(diff).toContain('Stale proposal');
    expect(diff).toContain('Lost response');
    await page.keyboard.press('Escape');
    await page.keyboard.press('Escape');
    expect(await dialog.isVisible()).toBe(true);
    expect(await field('edit').inputValue()).toBe('Stale proposal');
    await click('Keep editing');
    expect(await field('edit').inputValue()).toBe('Stale proposal');
    await page.keyboard.press('Escape');
    await page.keyboard.press('Escape');
    expect(await dialog.isVisible()).toBe(true);
    await click('Keep editing');
    expect(await field('edit').inputValue()).toBe('Stale proposal');
    // The disappearing Keep editing button can return focus to the document.
    // None of these keys may reach the canvas shortcuts on window.
    const leaked = await page.evaluateHandle(() => {
      const keys: string[] = [];
      window.addEventListener('keydown', e => keys.push(e.key));
      return keys;
    });
    for (const key of ['Delete', 'Backspace', 'Control+z', 'Control+y']) await page.keyboard.press(key);
    expect(await leaked.jsonValue()).toEqual([]);
    expect(await criterion()).toBe('One receipt');
    await click('Close');
    await click('Discard and close');
    await dialog.waitFor({ state:'hidden' });
    await analyze();
    await field('edit').fill('Return the first receipt');
    await click('Preview');
    await click('Apply, save all edits and run Check');
    await page.locator('modux-findings .box').waitFor();
    expect(await criterion()).toBe('Return the first receipt');
    await editor.leave('evolve');
    expect(editor.errors).toEqual([]);
  } finally { await b.stop(); }
});
