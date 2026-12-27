import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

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
  const button = page.getByRole('button',{name:'Keep local edits and reload'});
  await button.waitFor();
  await page.evaluate(() => (window as unknown as {__moduxSave():Promise<void>}).__moduxSave());
  const file = () => page.evaluate(() => JSON.parse(localStorage.getItem('archi-harness-catalog')!)['requirements/r.yaml']);
  expect(await file()).not.toContain('Local edit');
  await button.click();
  await expect.poll(file).toContain('Local edit');
  await button.waitFor({state:'hidden'});
  expect(await count()).toBe(9);
  expect(errors).toEqual([]);
});

it('signals the IDE on conflict and only discards the queue after confirmation', async () => {
  const { page } = await browsing.open({width:1400,height:849});
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog',JSON.stringify({
    'requirements/r.yaml':'id: r\nname: Original',
  })));
  await page.reload();
  const shell = page.locator('archi-shell');
  await shell.evaluate(e => {
    const w = window as unknown as {moduxBridge:(r:Record<string,unknown>)=>Promise<unknown>;__moduxReload():void};
    const send = w.moduxBridge;
    w.moduxBridge = r => {
      if (r.op === 'setModified') document.body.dataset.conflict = String(r.conflict);
      return send(r);
    };
    e.dispatchEvent(new CustomEvent('modux-command',{detail:{command:{
      kind:'set-element-field',type:'requirements',id:'r',path:['criterion'],value:'Draft',
    }}}));
    localStorage.setItem('archi-harness-catalog',JSON.stringify({'requirements/r.yaml':'id: r\nname: External'}));
    w.__moduxReload();
  });
  const body = page.locator('body');
  await expect.poll(() => body.getAttribute('data-conflict')).toBe('true');
  await page.getByRole('button',{name:'Discard local catalog edits…'}).click();
  expect(await body.getAttribute('data-conflict')).toBe('true');
  await page.getByRole('button',{name:'Confirm discard of unsaved catalog edits'}).click();
  await expect.poll(() => body.getAttribute('data-conflict')).toBe('false');
  await page.evaluate(() => (window as unknown as {__moduxSave():Promise<void>}).__moduxSave());
  expect(await page.evaluate(() => JSON.parse(localStorage.getItem('archi-harness-catalog')!)['requirements/r.yaml']))
    .toBe('id: r\nname: External');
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
  if (failed) await page.getByRole('button',{name:'Keep local edits and reload'}).click();
  await expect.poll(() => body.getAttribute('data-reloaded')).toBe('true');
  expect(await page.evaluate(() => localStorage.getItem('archi-harness-catalog'))).toContain('Queued edit');
});
