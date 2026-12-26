/** An HLA is told over the views of the project, and what they show knows it. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('a design gathers an analysis, a view with its comment and a decision', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'functionalAnalyses/af.yaml': 'id: af\nname: Order payments\n',
      'decisions/adr.yaml': 'id: adr\nname: Answer first\n',
      'useCases/uc.yaml': 'id: uc\nname: PayOrder\n',
    }));
    localStorage.setItem('archi-harness-view', 'viewId: pay\nname: Paying\nmemberIds: [uc]\ngeometry: {nodes: {uc: {x: 200, y: 200}}, edges: {}}\n');
  });
  await page.reload();
  const panel = page.locator('archi-shell .props');
  await page.locator('archi-shell select').filter({ hasText: 'New element of any type' }).selectOption('hlas');
  const fill = async (label: string, text: string) => { const input = panel.getByLabel(label); await input.fill(text); await input.press('Enter'); };
  await fill('+ functional analysis…', 'Order payments');
  await fill('+ view of the project…', 'Paying');
  await fill('What to see in Paying', 'The happy path');
  await fill('+ decision…', 'Answer first');
  await expect.poll(async () => (await editor.system()).hlas?.[0]).toMatchObject({
    analysisIds: ['af'], decisionIds: ['adr'], views: [{ view: 'views/this.modux-view.yaml', comment: 'The happy path' }],
  });

  await page.locator('archi-shell .row.child[data-id="uc"]').click();
  await panel.getByRole('button', { name: 'Where it is used' }).click();
  await expect.poll(() => panel.innerText()).toMatch(/Designs \(HLA\) that show it/i);
  expect(editor.errors).toEqual([]);
});
