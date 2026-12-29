import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

async function example(scenario = false) {
  const editor = await browsing.open({ width: 1100, height: 800 });
  const { page } = editor;
  await page.evaluate(includeScenario => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'projects/shop.yaml': 'id: shop\nname: Shop\npackageName: org.example.shop\noutputPath: generated\n',
    'requirements/r.yaml': 'id: r\ncode: R7\nname: Refund\ncriterion: One receipt\nresolvedByIds: [pay]\n',
    'useCases/pay.yaml': 'id: pay\nname: RefundBooking\ndescription: R7 One receipt\n' +
      (includeScenario ? 'scenarios: [{ id: lost, requirementIds: [r], text: One receipt }]\n' : ''),
  })), scenario);
  await page.reload();
  await page.locator('archi-shell .palette').waitFor();
  await page.evaluate(() => {
    type Op = Record<string, unknown>;
    const w = window as unknown as { moduxBridge: (r:Op) => Promise<unknown> };
    const bridge = w.moduxBridge;
    w.moduxBridge = async r => {
      if (r.op === 'canEvolve') return !sessionStorage.getItem('untrusted');
      if (r.op === 'writeView' && sessionStorage.getItem('save-error')) throw Error('Synthetic save failure');
      if (r.op === 'evolve') {
        sessionStorage.setItem('request', JSON.stringify(r));
        sessionStorage.setItem('snapshot', localStorage.getItem('archi-harness-catalog')!);
        return null;
      }
      return bridge(r);
    };
  });
  const dialog = page.getByRole('dialog', { name:'Evolve' });
  const click = (name:string) => page.getByRole('button', { name, exact:true }).click();
  const field = (name:string) => dialog.locator('[name="'+name+'"]');
  const analyze = async (intent:string) => {
    await click('Evolve');
    await field('target').selectOption('r');
    await field('intent').selectOption(intent);
    await field('goal').fill('Review repeated refunds');
    await click('Analyze');
    await field('edit').fill('Keep the original receipt');
    await click('Preview');
    await dialog.locator('article').waitFor();
  };
  const request = () => page.evaluate(() => sessionStorage.getItem('request'));
  return { editor, page, click, field, dialog, analyze, request };
}

it('previews derived changes and saves both files before requesting a fixed risk tier', async () => {
  const { editor, page, click, field, dialog, analyze, request } = await example();
  await analyze('rule');
  expect(await dialog.locator('article').innerText()).toContain('R7 Keep the original receipt');
  expect(await request()).toBeNull();
  await field('level').selectOption('COORDINATED');
  await field('refresh').uncheck();
  await click('Preview');
  expect(await dialog.locator('article').innerText()).not.toContain('R7 Keep the original receipt');
  await field('refresh').check();
  await click('Preview');
  expect(await field('level').inputValue()).toBe('COORDINATED');
  await click('Apply, save and verify · COORDINATED');
  await expect.poll(request).toBe(JSON.stringify({op:'evolve',level:'COORDINATED'}));
  const saved = await page.evaluate(() => JSON.parse(sessionStorage.getItem('snapshot')!));
  expect(saved['requirements/r.yaml']).toContain('Keep the original receipt');
  expect(saved['useCases/pay.yaml']).toContain('R7 Keep the original receipt');
  await editor.leave('evolve-verify');
  expect(editor.errors).toEqual([]);
});

it('does not downgrade risk or run Maven after a failed save', async () => {
  const { page, editor, field, click, request, analyze } = await example();
  await analyze('sensitive');
  expect(await field('level').locator('option').allTextContents()).toEqual(['CRITICAL']);
  await page.evaluate(() => sessionStorage.setItem('save-error','1'));
  await click('Apply, save and verify · CRITICAL');
  await page.getByRole('alert').filter({ hasText: 'Synthetic save failure' }).waitFor();
  expect(await request()).toBeNull();
  await page.evaluate(() => sessionStorage.removeItem('save-error'));
  await analyze('rule');
  expect(await field('level').locator('option').allTextContents()).toEqual(['CRITICAL']);
  await click('Save and verify · CRITICAL');
  await expect.poll(request).toBe(JSON.stringify({op:'evolve',level:'CRITICAL'}));
  expect(await page.getByRole('alert').filter({ hasText: 'Synthetic save failure' }).count()).toBe(0);
  await page.close();
  expect(editor.errors).toEqual([]);
});

it('rechecks host availability before committing a proposal', async () => {
  const { page, editor, dialog, click, request, analyze } = await example();
  await analyze('sensitive');
  await page.evaluate(() => sessionStorage.setItem('untrusted','1'));
  await click('Apply, save and verify · CRITICAL');
  await dialog.getByText('Verification unavailable in this project.').waitFor();
  expect(await request()).toBeNull();
  expect((await editor.system()).requirements[0].criterion).toBe('One receipt');
  await page.close();
  expect(editor.errors).toEqual([]);
});

it('can verify an unchanged catalog without generating a new model edit', async () => {
  const { page, editor, field, dialog, click, request } = await example();
  await click('Evolve');
  await field('target').selectOption('r');
  await field('goal').fill('Review the current state');
  await click('Analyze');
  await click('Preview');
  await dialog.locator('article').waitFor();
  expect(await dialog.getByRole('button', { name:'Apply', exact:true }).isDisabled()).toBe(true);
  await click('Save and verify · LOCAL');
  await expect.poll(request).toBe(JSON.stringify({op:'evolve',level:'LOCAL'}));
  expect((await editor.system()).requirements[0].criterion).toBe('One receipt');
  await page.close();
  expect(editor.errors).toEqual([]);
});

it('requires at least coordinated verification for a linked scenario', async () => {
  const { page, editor, field, analyze } = await example(true);
  await analyze('rule');
  expect(await field('level').locator('option').allTextContents()).toEqual(['COORDINATED', 'CRITICAL']);
  await page.close();
  expect(editor.errors).toEqual([]);
});
