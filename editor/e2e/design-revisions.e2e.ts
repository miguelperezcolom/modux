import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('compares a read-only reference, imports it once and creates an HLA over a saved view', async () => {
  const editor = await browsing.open({ width: 1400, height: 849 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'projects/shop.yaml': 'id: shop\nname: Shop\npackageName: org.example.shop\noutputPath: generated\n',
  })));
  await page.reload();
  await page.getByRole('button', { name: 'Design review', exact: true }).click();
  await page.evaluate(() => {
    const host = window as unknown as {moduxBridge:(r:Record<string,string>) => Promise<unknown>};
    const original = host.moduxBridge;
    const source: Record<string,string> = {
      'functionalAnalyses/a.yaml': 'id: a\nname: Sales\nuseCaseIds: [sell]\nrequirementIds: [r]',
      'useCases/sell.yaml': 'id: sell\nname: Sell',
      'requirements/r.yaml': 'id: r\nname: Sale\ncode: ORD01\ncriterion: Issue ticket\nresolvedByIds: [sell]',
    };
    host.moduxBridge = async req => {
      if (req.op === 'resolveProject') return 'ref';
      if (req.root !== 'ref') return original(req);
      if (req.op === 'listDirs') return ['functionalAnalyses','useCases','requirements'];
      if (req.op === 'list') return Object.keys(source).filter(k => k.startsWith(req.path+'/')).map(k => k.split('/')[1]);
      if (req.op === 'read') return source[req.path];
      if (req.op === 'exists') return req.path in source;
      throw Error('Unexpected reference operation');
    };
  });
  const dialog = page.getByRole('dialog',{name:'Design review'});
  const press = (name:string) => dialog.getByRole('button',{name,exact:true}).first().click();
  await press('Compare');
  await dialog.getByLabel('Read-only project path').fill('ref');
  await press('Load reference');
  const revisions = dialog.locator('modux-design-revisions');
  const compare = revisions.getByRole('button',{name:'Compare'});
  await compare.click();
  await press('Apply');
  await compare.click();
  await revisions.getByText('0 changes').waitFor();
  await press('Back');
  await press('Architecture');
  await press('Refresh views');
  await dialog.getByLabel('New revision title').fill('Sales design');
  await dialog.getByLabel('Summary').fill('Show the context');
  await dialog.getByLabel('Sales',{exact:true}).check();
  await dialog.getByLabel(/Available.*this.modux-view/).check();
  await press('Preview revision');
  await press('Apply');
  await revisions.getByText('Applied to the local catalog.').waitFor();
  const result = await editor.system();
  expect(result.requirements).toHaveLength(1);
  expect(result.hlas[0].views).toEqual([{view:'views/this.modux-view.yaml'}]);
  expect(editor.errors).toEqual([]);
});
