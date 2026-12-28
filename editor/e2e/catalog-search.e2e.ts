import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('finds folded elements by owner, ID and code, inspecting without adding', async () => {
  const editor = await browsing.open({ width: 1400, height: 849 });
  const { page } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'boundedContexts/front.yaml': 'id: front\nname: Recepción\nuseCaseIds: [existing]\n',
      'boundedContexts/sales.yaml': 'id: sales\nname: Sales\nuseCaseIds: [other]\n',
      'useCases/existing.yaml': 'id: existing\nname: CancelRoom\n',
      'useCases/other.yaml': 'id: other\nname: CancelRoom\n',
      'requirements/r.yaml': 'id: r\nname: Refund once\ncode: RF-07\n',
      'functionalAnalyses/a.yaml': 'id: a\nname: Front office\n',
      'aiAgents/helper.yaml': 'id: helper\nname: Helper\n',
      'requirements/n.yaml': 'id: numeric\ncode: 101\n',
      'hlas/h.yaml': 'id: h\nname: Arrival design\n',
    }));
    localStorage.setItem('archi-harness-view',
      'viewId: v\nname: Desk\nmemberIds: [existing]\ngeometry: {nodes: {existing: {x: 120, y: 120}}, edges: {}}\n');
  });
  await page.reload();
  const panel = page.locator('archi-shell .tree');
  const search = panel.getByRole('combobox', { name: /Find by name/ });
  const panels = panel.locator('modux-deployments, modux-agent-review');
  const original = await panels.elementHandles();
  expect(original.length).toBe(2);
  await search.fill('numeric');
  expect(await panel.getByRole('option').count()).toBe(1);
  for (const el of original) expect(await el.evaluate(x => x.isConnected && (x as HTMLElement).hidden)).toBe(true);
  await search.press('Escape');
  for (const el of original) expect(await el.evaluate(x => x.isConnected && !(x as HTMLElement).hidden)).toBe(true);
  const fold = panel.locator('.row.folder', { hasText: 'Behavior' });
  await fold.click();
  await search.fill('recepcion cancel');
  expect(await panel.getByRole('option').innerText()).toContain('In this view');
  await search.press('Enter');
  expect(await panel.locator('.sel').getAttribute('data-id')).toBe('existing');
  await search.fill('cancel sales');
  expect(await panel.getByRole('option').innerText()).toContain('Outside this view');
  await search.press('Enter');
  expect(await panel.locator('.sel').getAttribute('data-id')).toBe('other');
  expect(await search.evaluate(x => x.matches(':focus'))).toBe(true);
  for (const [q, id] of [['rf-07', 'r'], ['front office', 'a'], ['arrival design', 'h']]) {
    await search.fill(q);
    await search.press('Enter');
    expect(await panel.locator('.sel').getAttribute('data-id')).toBe(id);
  }
  await search.fill('not-in-this-project');
  expect(await panel.getByRole('status').innerText()).toContain('No results');
  await search.press('Escape');
  expect(await search.inputValue()).toBe('');
  expect(await fold.innerText()).toContain('▶');
  await editor.system();
  expect((await editor.view()).memberIds).toEqual(['existing']);
  expect(editor.errors).toEqual([]);
});

it('navigates multiple result pages, keeps arrow keys local, and updates renamed entries', async () => {
  const editor = await browsing.open({ width: 1200, height: 760 });
  const { page } = editor;
  await page.evaluate(() => {
    const models = Array.from({ length: 125 }, (_, i) => {
      const id = 'm' + String(i).padStart(3, '0');
      return ['models/' + id + '.yaml', JSON.stringify({ id, name: 'Folio' + id })];
    });
    localStorage.setItem('archi-harness-catalog', JSON.stringify(Object.fromEntries(models)));
  });
  await page.reload();
  const panel = page.locator('archi-shell .tree');
  const search = panel.locator('.treesearch');
  await panel.locator('.catalog-more').waitFor();
  expect(await panel.locator('.row.child').count()).toBe(120);
  await panel.getByRole('button', { name: 'Show more (5 left)' }).click();
  expect(await panel.locator('.row.child').count()).toBe(125);
  await search.fill('folio');
  await search.dispatchEvent('keydown', { key: 'Enter', isComposing: true });
  await search.press('Control+Enter');
  expect(await panel.locator('.sel').count()).toBe(0);
  expect(await panel.getByRole('option').count()).toBe(40);
  await search.press('PageDown');
  await search.press('ArrowDown');
  expect(await search.getAttribute('aria-activedescendant')).toBe('match-41');
  await search.press('Enter');
  expect(await panel.locator('.sel').getAttribute('data-id')).toBe('m041');
  await panel.getByRole('button', { name: 'Next results' }).click();
  expect(await panel.getByRole('status').innerText()).toContain('81–120 of 125');
  await search.press('PageDown');
  expect(await panel.getByRole('option').count()).toBe(5);
  await search.press('ArrowUp');
  await search.press('Enter');
  expect(await panel.locator('.sel').getAttribute('data-id')).toBe('m119');
  const input = page.locator('archi-shell .props .form input').first();
  await input.fill('Revised');
  await input.blur();
  await search.fill('revised');
  await expect.poll(() => panel.getByRole('option').getAttribute('data-id')).toBe('m119');
  await search.fill('m119');
  await panel.getByRole('option').dblclick();
  await editor.system();
  expect((await editor.view()).memberIds).toEqual(['m119']);
  expect(editor.errors).toEqual([]);
});

it('finds a nested field beyond the initial folder window without rendering every field', async () => {
  const editor = await browsing.open({ width: 1200, height: 760 });
  const { page } = editor;
  await page.evaluate(() => {
    const fields = Array.from({ length: 2000 }, (_, i) =>
      ({ id: 'item-' + i, name: 'Entry' + String(i).padStart(4, '0'), type: 'string' }));
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'models/ledger.yaml': JSON.stringify({ id: 'ledger', name: 'Ledger', fields }),
    }));
  });
  await page.reload();
  const panel = page.locator('archi-shell .tree');
  const search = panel.locator('.treesearch');
  await panel.locator('.catalog-more').first().waitFor();
  expect(await panel.locator('.row.child').count()).toBeLessThan(130);
  await search.fill('ledger entry');
  expect(await panel.getByRole('status').innerText()).toContain('1–40 of 2000');
  await search.press('ArrowUp');
  await search.press('Enter');
  expect(await panel.locator('.sel').getAttribute('data-id')).toBe('item-1999');
  await search.press('Escape');
  expect(await panel.locator('.sel').getAttribute('data-id')).toBe('item-1999');
  expect(editor.errors).toEqual([]);
});
