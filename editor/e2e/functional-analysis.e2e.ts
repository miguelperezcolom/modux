/** A functional analysis is written before any design, and each requirement says what resolves it. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('an analysis gathers new requirements and use cases, and a drawn requirement becomes one', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'archimateElements/old.yaml': 'id: old\nname: Fast\nconcept: Requirement\n',
    'boundedContexts/bc.yaml': 'id: bc\nname: Payments\n',
    'archimateRelations/rel.yaml': 'id: rel\nsourceId: bc\ntargetId: old\ntype: realization\n',
  })));
  await page.reload();
  const panel = page.locator('archi-shell .props');
  await page.locator('archi-shell select').filter({ hasText: 'New element of any type' }).selectOption('functionalAnalyses');
  await panel.getByLabel('Objective').fill('Charge without help');
  await panel.getByLabel('Objective').blur();
  const fill = async (label: string, text: string) => { const input = panel.getByLabel(label); await input.fill(text); await input.press('Enter'); };
  await fill('+ new use case: its name', 'PayOrder');
  await fill('+ new requirement: what it asks for', 'An order is paid once');
  await expect.poll(() => panel.innerText()).toMatch(/An order is paid once[\s\S]*Functional · unresolved[\s\S]*PayOrder[\s\S]*not designed yet/);

  expect(await page.locator('archi-shell .row.folder').first().innerText()).toMatch(/Functional analyses/);
  await panel.getByRole('button', { name: 'An order is paid once' }).click();
  await fill('+ something that resolves it…', 'PayOrder');
  await fill('Code', 'RF-07');
  const system = () => editor.system();
  const useCase = async () => (await system()).useCases.find((u) => u.name === 'PayOrder')!.id;
  await expect.poll(async () => (await system()).requirements.find((r) => r.code === 'RF-07')?.resolvedByIds).toEqual([await useCase()]);

  // the one that was only a drawing keeps its id, and what was drawn as realizing it counts
  await page.locator('archi-shell .row.child[data-id="old"]').click();
  await panel.getByRole('button', { name: 'Make it a requirement' }).click();
  await panel.getByLabel('Kind', { exact: true }).selectOption('NON_FUNCTIONAL');
  await expect.poll(() => panel.innerText()).toMatch(/Payments[\s\S]*drawn/);
  expect((await system()).archimateElements ?? []).toEqual([]);
  await expect.poll(async () => (await system()).requirements.find((r) => r.id === 'old')).toMatchObject({ name: 'Fast', kind: 'NON_FUNCTIONAL' });
  expect(editor.errors).toEqual([]);
});
