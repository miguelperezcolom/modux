import { expect, it } from 'vitest';
import { Browsing } from './editor.js';

it('traces an HLA gap back to its requirement, then opens the linked analysis, decision and scenario owner', async () => {
  const b = await Browsing.start();
  try {
    const editor = await b.open({ width: 1400, height: 849 });
    const page = editor.page;
    await page.evaluate(() => {
      const requirements = Array.from({ length: 25 }, (_, n) => ({
        id: 'r' + n, code: 'RF-' + n, name: 'Requirement ' + n,
        criterion: n === 24 ? '' : 'One receipt', evidence: n === 24 ? '' : 'Audit record',
        resolvedByIds: ['pay'],
      }));
      const catalog = Object.fromEntries(requirements.map(r => ['requirements/' + r.id + '.yaml', JSON.stringify(r)]));
      catalog['functionalAnalyses/af.yaml'] = JSON.stringify({ id: 'af', name: 'Checkout', requirementIds: requirements.map(r => r.id) });
      catalog['useCases/pay.yaml'] = JSON.stringify({ id: 'pay', name: 'PayOrder', scenarios: [{ id: 's', name: 'Lost receipt', requirementIds: ['r0'] }] });
      catalog['decisions/adr.yaml'] = JSON.stringify({ id: 'adr', name: 'Answer first', decision: 'Issue the receipt later' });
      catalog['hlas/h.yaml'] = JSON.stringify({
        id: 'h', name: 'Payments design', revision: 'v3', governance: 'CHG-12', analysisIds: ['af'],
        decisionIds: ['adr'], views: [{ view: 'views/this.modux-view.yaml' }],
      });
      localStorage.setItem('archi-harness-catalog', JSON.stringify(catalog));
      localStorage.setItem('archi-harness-view', 'viewId: payment\nname: Booking\nmemberIds: [pay]\ngeometry: {nodes: {pay: {x: 90, y: 120}}, edges: {}}\n');
    });
    await page.reload();
    const props = page.locator('archi-shell .props');
    const panel = props.locator('modux-lifecycle');
    const open = async () => {
      const toggle = panel.getByRole('button', { name: /Lifecycle trace/ });
      if (await toggle.getAttribute('aria-expanded') === 'false') await toggle.click();
    };
    const choose = async (label: string) => panel.getByRole('button', { name: label, exact: true }).click();
    await page.locator('archi-shell .row.child[data-id=h]').click();
    await open();
    await expect.poll(() => panel.locator('article').count()).toBe(20);
    await choose('Next');
    await expect.poll(() => panel.locator('article').count()).toBe(5);
    await panel.getByLabel('Only requirements with gaps').check();
    await expect.poll(() => panel.locator('article').count()).toBe(1);
    expect(await panel.locator('article').innerText()).toContain('No scenario or evidence reference');
    await choose('RF-24 · Requirement 24');
    await props.getByLabel('Criterion', { exact: true }).fill('Reconcile every retry');
    await props.getByLabel('Criterion', { exact: true }).blur();
    await open();
    await choose('Checkout');
    await open();
    await choose('Payments design');
    await open();
    await panel.locator('summary').click();
    expect(await panel.locator('details').innerText()).toContain('CHG-12');
    await choose('Answer first');
    await expect.poll(() => props.locator('modux-lifecycle').count()).toBe(0);
    await page.locator('archi-shell .row.child[data-id=h]').click();
    await open();
    await panel.getByRole('searchbox').fill('Lost receipt');
    await panel.locator('article').getByRole('button', { name: 'Booking' }).waitFor();
    await choose('PayOrder: Lost receipt');
    await props.getByRole('button', { name: '+ scenario' }).waitFor();
    expect((await editor.system()).requirements.find(r => r.id === 'r24')?.criterion).toBe('Reconcile every retry');
    expect(editor.errors).toEqual([]);
  } finally { await b.stop(); }
});
