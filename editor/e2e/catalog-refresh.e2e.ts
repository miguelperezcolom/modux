import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

/** The editor saves by itself a second and a half after the last edit. */
const SAVES = { timeout: 6000 };

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('reloads a catalog without resetting the view and warns about pending writes', async () => {
  const { page, errors } = await browsing.open({width:1400,height:849});
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog',JSON.stringify({'requirements/r.yaml':'id: r\nname: First'}));
    localStorage.setItem('archi-harness-view',JSON.stringify({viewId:'design',memberIds:['r'],
      geometry:{nodes:{r:{x:448,y:271}},edges:{}}}));
  });
  await page.reload();
  const shell = page.locator('archi-shell');
  await shell.waitFor();
  const count = () => shell.evaluate(e => (e as unknown as {store:{all(type:string):unknown[]}}).store.all('requirements').length);
  expect(await count()).toBe(1);
  await page.evaluate(() => {
    const catalog = JSON.parse(localStorage.getItem('archi-harness-catalog')!);
    for(let i=1;i<=8;i++) catalog['requirements/r'+i+'.yaml'] = 'id: r'+i+'\nname: Added'+i;
    localStorage.setItem('archi-harness-catalog', JSON.stringify(catalog));
    (window as unknown as {__moduxReload():void}).__moduxReload();
  });
  await expect.poll(count).toBe(9);
  expect(await shell.evaluate(e => (e as unknown as {view:{members:unknown[]}}).view.members[0])).toMatchObject({x:448,y:271});
  await shell.evaluate(e => {
    e.dispatchEvent(new CustomEvent('modux-command',{detail:{command:{
      kind:'set-element-field',type:'requirements',id:'r',path:['criterion'],value:'Local edit',
    }}}));
    (window as unknown as {__moduxReload():void}).__moduxReload();
  });
  // a catalog that only grew is not a clash: the edit stays, is saved, and nothing is asked
  const file = () => page.evaluate(() => JSON.parse(localStorage.getItem('archi-harness-catalog')!)['requirements/r.yaml']);
  await expect.poll(file, SAVES).toContain('Local edit');
  expect(await page.locator('.banner').count()).toBe(0);
  expect(await count()).toBe(9);
  expect(errors).toEqual([]);
});

/** One requirement on the canvas, edited here and on disk. `notice`: whether the IDE says so before the save. */
async function bothEdit(mine: string, disk: string, notice: boolean) {
  const { page, errors } = await browsing.open({width:1400,height:849});
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog',JSON.stringify({'requirements/r.yaml':'id: r\nname: Original\ncriterion: Old'}));
    localStorage.setItem('archi-harness-view',JSON.stringify({viewId:'design',memberIds:['r'],geometry:{nodes:{r:{x:448,y:271}},edges:{}}}));
  });
  await page.reload();
  const shell = page.locator('archi-shell');
  await shell.evaluate((e, [value, content, told]) => {
    const w = window as unknown as {moduxBridge:(r:Record<string,unknown>)=>Promise<unknown>;__moduxReload():void};
    const send = w.moduxBridge;
    w.moduxBridge = r => {
      if (r.op === 'setModified') document.body.dataset.conflict = String(r.conflict);
      return send(r);
    };
    e.dispatchEvent(new CustomEvent('modux-command',{detail:{command:{
      kind:'set-element-field',type:'requirements',id:'r',path:['criterion'],value,
    }}}));
    localStorage.setItem('archi-harness-catalog',JSON.stringify({'requirements/r.yaml':content,'requirements/z.yaml':'id: z\nname: New'}));
    if (told) w.__moduxReload();
  }, [mine, disk, notice] as const);
  const saved = () => page.evaluate(() => JSON.parse(localStorage.getItem('archi-harness-catalog')!)['requirements/r.yaml'] as string);
  const save = () => page.evaluate(() => (window as unknown as {__moduxSave():Promise<void>}).__moduxSave());
  return { page, errors, saved, save, conflict: () => page.locator('body').getAttribute('data-conflict') };
}

for (const notice of [true, false]) it('merges two edits of one element ' + (notice ? 'when told' : 'although the notice has not arrived'), async () => {
  const { page, errors, saved } = await bothEdit('Mine', 'id: r\nname: External\ncriterion: Old', notice);
  await expect.poll(saved, SAVES).toContain('Mine'); // saved by itself
  expect(await saved()).toContain('External');
  expect(await page.locator('.banner').count()).toBe(0);
  expect(errors).toEqual([]);
});

for (const [button, stays, goes] of [['Keep mine', 'Mine', 'Theirs'], ['Keep what is on disk', 'Theirs', 'Mine']])
  it('asks when both changed the same thing: ' + button, async () => {
    const { page, saved, save, conflict } = await bothEdit('Mine', 'id: r\nname: External\ncriterion: Theirs', button === 'Keep mine');
    const said = page.locator('.banner');
    await said.waitFor();
    expect(await said.textContent()).toMatch(/criterion.*yours «Mine», on disk «Theirs»/s);
    expect(await conflict()).toBe('true');
    await save();
    expect(await saved()).toContain('Theirs'); // nothing is written while nobody has chosen
    await page.getByRole('button',{name:button}).click();
    await said.waitFor({state:'detached'});
    await expect.poll(conflict).toBe('false');
    await save();
    expect(await saved()).toContain(stays);
    expect(await saved()).not.toContain(goes);
    expect(await saved()).toContain('External');
  });

it('merges the drawing too: a box each', async () => {
  const { page } = await browsing.open({width:1400,height:849});
  const doc = (nodes: Record<string,{x:number;y:number}>) => ({viewId:'design',memberIds:Object.keys(nodes),geometry:{nodes,edges:{}}});
  await page.evaluate(([catalog, view]) => {
    localStorage.setItem('archi-harness-catalog',catalog);
    localStorage.setItem('archi-harness-view',view);
  }, [JSON.stringify({'requirements/r.yaml':'id: r\nname: R','requirements/q.yaml':'id: q\nname: Q'}), JSON.stringify(doc({r:{x:100,y:100}}))] as const);
  await page.reload();
  const shell = page.locator('archi-shell');
  type Shell = {view:{members:{id:string;x:number;y:number;w:number;h:number}[]}};
  await shell.evaluate((e, theirs) => {
    const members = (e as unknown as Shell).view.members.map(m => ({...m,x:140}));
    e.dispatchEvent(new CustomEvent('view-changed',{detail:{view:{members}}}));
    void (window as unknown as {moduxBridge:(r:unknown)=>Promise<unknown>}).moduxBridge({op:'writeView',content:theirs});
  }, JSON.stringify(doc({r:{x:100,y:100},q:{x:500,y:300}})));
  const boxes = () => shell.evaluate(e => (e as unknown as Shell).view.members.map(({id,x,y}) => ({id,x,y})));
  await expect.poll(boxes, SAVES).toEqual([{id:'r',x:140,y:100},{id:'q',x:500,y:300}]);
  await expect.poll(() => page.evaluate(() => localStorage.getItem('archi-harness-view')), SAVES).toMatch(/x: 140[\s\S]*x: 500/);
});

for (const failed of [false, true]) it('queues a reload behind a ' + (failed ? 'failed' : 'slow') + ' save', async () => {
  const { page } = await browsing.open({width:1400,height:849});
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog',JSON.stringify({
    'requirements/r.yaml':'id: r\nname: Original',
  })));
  await page.addInitScript((fail: boolean) => {
    type Send = (req:Record<string,unknown>)=>Promise<unknown>;
    let send: Send, paused = true;
    Object.defineProperty(window, 'moduxBridge', {
      set(value: Send) { send = value; },
      get: () => async (req:Record<string,unknown>) => {
        if (req.op === 'flush' && paused) {
          paused = false;
          document.body.dataset.saving = 'true';
          await new Promise<void>(resolve => window.addEventListener('resume-save',() => resolve(),{once:true}));
          if (fail) throw Error('Unavailable');
        }
        if (req.op === 'list' && document.body.dataset.saving) document.body.dataset.reloaded = 'true';
        return send(req);
      },
    });
  },failed);
  await page.reload();
  const shell = page.locator('archi-shell');
  await shell.evaluate(e => {
    e.dispatchEvent(new CustomEvent('modux-command',{detail:{command:{
      kind:'set-element-field',type:'requirements',id:'r',path:['criterion'],value:'Queued edit',
    }}}));
    (window as unknown as {__moduxSave():void}).__moduxSave();
  });
  const body = page.locator('body');
  await expect.poll(() => body.getAttribute('data-saving')).toBe('true');
  await page.evaluate(() => (window as unknown as {__moduxReload():void}).__moduxReload());
  expect(await body.getAttribute('data-reloaded')).toBeNull();
  await page.evaluate(() => window.dispatchEvent(new Event('resume-save')));
  await expect.poll(() => body.getAttribute('data-reloaded')).toBe('true');
  // a save that failed is tried again by itself
  await expect.poll(() => page.evaluate(() => localStorage.getItem('archi-harness-catalog')), SAVES).toContain('Queued edit');
});
