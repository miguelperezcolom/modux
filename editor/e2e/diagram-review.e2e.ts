import { it, expect } from 'vitest';
import { Browsing } from './editor.js';

it('compares a persisted snapshot after reopening the view without changing the model', async () => {
  const b = await Browsing.start();
  try {
    const editor = await b.open({ width: 1500, height: 900 });
    const page = editor.page;
    const load = async (after: boolean) => {
      await page.evaluate(after => {
        const catalog = JSON.parse(localStorage.getItem('archi-harness-catalog') ?? '{}');
        catalog['services/pay.yaml'] = JSON.stringify({id:'pay', name:'Payments', port:after ? 9090 : 8080, database:'ledger'});
        catalog['services/shop.yaml'] = JSON.stringify({id:'shop', name:after ? 'Storefront' : 'Shop'});
        if (after) delete catalog['services/reports.yaml'];
        else catalog['services/reports.yaml'] = JSON.stringify({id:'reports', name:'Old reports'});
        if (after) catalog['services/invoices.yaml'] = JSON.stringify({id:'invoices', name:'Invoices', database:'ledger'});
        localStorage.setItem('archi-harness-catalog', JSON.stringify(catalog));
        const nodes = {shop:{x:140,y:100}, pay:{x:400,y:100}, 'infra:database:ledger':{x:660,y:100},
          ...(after ? {invoices:{x:400,y:280}} : {reports:{x:140,y:280}})};
        localStorage.setItem('archi-harness-view', JSON.stringify({viewId:'checkout', memberIds:Object.keys(nodes), geometry:{nodes,edges:{}}}));
      }, after);
      await page.reload();
      await page.locator('button[data-review]').click();
    };
    await load(false);
    const dialog = page.locator('modux-diagram-review dialog');
    await dialog.locator('input').fill('v1.0');
    await dialog.locator('button.primary').click();
    await dialog.locator('nav').waitFor();
    expect(await dialog.locator('button.primary').isDisabled()).toBe(true);
    await load(true);
    await dialog.locator('nav').waitFor();
    expect(await dialog.locator('[data-change="modified"]').count()).toBe(2);
    expect(await dialog.locator('[data-change="added"]').count()).toBe(2);
    expect(await dialog.locator('[data-change="removed"]').count()).toBe(1);
    expect(await dialog.locator('aside').innerText()).toContain('Shop → Storefront');
    await dialog.locator('input').fill('v1.0');
    expect(await dialog.locator('button.primary').isDisabled()).toBe(true);
    for (const [mode, count] of [['before',4], ['after',4], ['diff',5]] as const) {
      await dialog.locator(`[data-mode="${mode}"]`).click();
      await expect.poll(() => dialog.locator('g[data-node-id]').count()).toBe(count);
    }
    await page.keyboard.press('Escape');
    await dialog.waitFor({ state: 'hidden' });
    expect(await page.locator('archi-shell .canvas-wrap g[data-node-id]').count()).toBe(4);
    expect(editor.errors).toEqual([]);
  } finally { await b.stop(); }
});
