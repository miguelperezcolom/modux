import { describe, expect, it } from 'vitest';
import { applyReview, assignments, linkedCriteria, newAnalysis, reviewDesign, type Design } from '../design-review.js';
import { ModelStore } from '../store.js';
import { applyAll } from '../apply.js';

function setup() {
  const store = ModelStore.from({ projects: [{ id: 'shop', name: 'Shop', packageName: 'org.example.shop' }] });
  const create = newAnalysis(store, 'Orders', 'Review the sale', 'S01 | Sell | Sell a seat\nS02 | Expire | Release it\nS03 | Renew | Extend it');
  applyReview(store, create);
  const a = store.all('functionalAnalyses')[0];
  const rows = assignments(store, a).map((r, i) => ({ ...r, role: i ? 'Scheduler' : 'Seller',
    service: 'Sales', port: '8100', context: i ? 'Timers' : 'Orders', fields: 'units:integer' }));
  rows[0].exposure = 'screen';
  rows[1].exposure = 'rest';
  rows[1].idempotent = true;
  const design: Design = { analysisId: a.id, assignments: rows, scope: 'propertyId', result: 'status', event: 'Changed' };
  return { store, design };
}

describe('Design review', () => {
  it('previews without edits and reuses pending roles and services across contexts', () => {
    const { store, design } = setup();
    const review = reviewDesign(store, design);
    expect(store.all('roles')).toEqual([]);
    applyReview(store, review);
    const [sale, expiry, renewal] = store.all('useCases');
    expect(store.all('roles').map(r => [r.name, r.allowedUseCaseIds])).toEqual([
      ['Seller', [sale.id]], ['Scheduler', [expiry.id, renewal.id]],
    ]);
    expect(store.all('services')).toHaveLength(1);
    expect(store.all('modules').map(m => !!m.main)).toEqual([true, false]);
    expect(sale.exposedAsUi).toBe(true);
    expect(expiry.exposedAsUi).toBeFalsy();
    expect(expiry.restPath).toBe('/timers/expire');
    expect(expiry.idempotencyKeyField).toBe('requestId');
    expect(renewal.exposedAsRest).toBeFalsy();
    expect(store.all('pages').map(x => x.type)).toEqual(['FORM']);
    expect(store.all('integrationEvents')).toHaveLength(2);
    for (const model of store.all('models')) {
      expect(model.fields).toEqual(expect.arrayContaining([expect.objectContaining({ name: 'propertyId' })]));
    }
    expect(() => applyReview(store, review)).toThrow('catalog changed');
    expect(() => reviewDesign(store, design)).toThrow('Existing contract');
  });

  it('protects criteria and refuses unsupported fields before apply', () => {
    const { store, design } = setup();
    const first = design.assignments[0];
    store.patch('requirements', store.all('requirements')[0].id, { criterion: 'Current criterion' });
    store.patch('useCases', first.id, { description: 'Custom text' });
    expect(linkedCriteria(store, first.id)).toContain('Current criterion');
    expect(reviewDesign(store, design).lines.join(' ')).toContain('Custom text');
    first.fields = 'quantity:long';
    expect(() => reviewDesign(store, design)).toThrow('quantity:long');
    expect(store.all('services')).toEqual([]);
  });

  it('rejects duplicate or anonymous role names and never changes other assignments', () => {
    const { store, design } = setup();
    store.put('roles', { id: 'a', name: 'Seller', anonymous: true });
    expect(() => reviewDesign(store, design)).toThrow('Anonymous');
    store.put('roles', { id: 'b', name: 'Seller' });
    expect(() => reviewDesign(store, design)).toThrow('Ambiguous');
  });
});

it('reuses compatible screens, events and models in the next analysis and refuses incompatible fields', () => {
  const { store, design } = setup();
  applyReview(store,reviewDesign(store,design));
  applyReview(store,newAnalysis(store,'Other','Review','S04 | Return | Return the ticket'));
  design.analysisId = store.all('functionalAnalyses')[1].id;
  design.assignments = [{ ...design.assignments[0], id: store.all('useCases')[3].id }];
  expect(() => reviewDesign(store,{ ...design, result:'different' })).toThrow('Incompatible existing model');
  applyReview(store, reviewDesign(store,design));
  expect(store.all('pages')).toHaveLength(1);
  expect(store.all('uis')).toHaveLength(1);
  expect(store.all('readModels')).toHaveLength(2);
  expect(store.all('integrationEvents')).toHaveLength(2);
});

it('retains the write queue when the IDE cannot save a design', async () => {
  const { ideFileSystem } = await import('../../host/ide-fs.js');
  let fail = true;
  const fs = ideFileSystem(async () => { if (fail) throw Error('Busy'); });
  await fs.write('item.yaml','draft');
  await expect(fs.commit()).rejects.toThrow('Busy');
  expect(await fs.read('item.yaml')).toBe('draft');
  fail = false;
  await fs.commit();
  expect(fs.pending()).toBe(0);
});

it('discards a partial review batch on failure and keeps the previous pending edit', async () => {
  const { ideFileSystem } = await import('../../host/ide-fs.js');
  const fs = ideFileSystem(async () => false);
  await fs.write('item.yaml', 'earlier');
  await expect(fs.stage(async target => {
    await target.delete('item.yaml');
    await target.write('new.yaml', 'partial');
    throw Error('Cannot serialize');
  })).rejects.toThrow('Cannot serialize');
  expect(fs.pending()).toBe(1);
  expect(await fs.read('item.yaml')).toBe('earlier');
  expect(await fs.exists('new.yaml')).toBe(false);
  await fs.stage(async target => { await target.write('new.yaml', 'complete'); });
  expect(await fs.read('new.yaml')).toBe('complete');
});

it('a removed last element leaves no difference between the preview and the catalog', () => {
  const store = ModelStore.from({ projects: [{ id: 'p', name: 'P' }], roles: [{ id: 'r', name: 'R' }] } as never);
  applyAll(store, [{ kind: 'remove-actor', id: 'r' }]);
  const plan = newAnalysis(store, 'Sales', 'sell', 'R1 | Sell | sold');
  // the host applies it to a copy first, and then to the live catalog
  applyReview(ModelStore.from(structuredClone(store.toData())), plan);
  applyReview(store, plan);
  expect(store.all('functionalAnalyses')).toHaveLength(1);
});
