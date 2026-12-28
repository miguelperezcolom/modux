import { describe, expect, it, vi } from 'vitest';
import { apply } from '../apply.js';
import { project } from '../project.js';
import { ModelStore } from '../store.js';

describe('projecting a large catalog', () => {
  it('scans each bucket a fixed number of times after a rename, independent of context count', () => {
    const scans = (size: number) => {
      const rows = Array.from({ length: size }, (_, i) => i);
      const store = ModelStore.from({
        boundedContexts: rows.map(i => ({
          id: 'bc' + i, useCaseIds: ['u' + i], projectionIds: ['p' + i],
          sagaIds: ['g' + i], subscriptionIds: ['s' + i],
        })),
        useCases: rows.map(i => ({ id: 'u' + i })),
        modules: rows.map(i => ({ id: 'm' + i, boundedContextId: 'bc' + i })),
        services: rows.map(i => ({ id: 'd' + i, moduleIds: ['m' + i] })),
        projections: rows.map(i => ({ id: 'p' + i })),
        sagas: rows.map(i => ({ id: 'g' + i })),
        subscriptions: rows.map(i => ({ id: 's' + i })),
      });
      const last = size - 1;
      apply(store, { kind: 'rename-element', type: 'use-case', id: 'u' + last, name: 'Checkout' });
      const all = vi.spyOn(store, 'all');
      const model = project(store);
      expect(model.boundedContexts[last]).toMatchObject({
        serviceId: 'd' + last, useCases: [{ id: 'u' + last, name: 'Checkout' }],
      });
      for (const list of [model.projections, model.sagas, model.subscriptions]) {
        expect(list?.[last].boundedContextId).toBe('bc' + last);
      }
      expect(store.changes()).toEqual({ written: [{ type: 'useCases', id: 'u' + last }], deleted: [] });
      return all.mock.calls.length;
    };
    expect(scans(1000)).toEqual(scans(1));
  });

  it('keeps store order, explicit owners and first-list matches through moves and reloads', () => {
    const store = ModelStore.from({
      boundedContexts: [
        { id: 'a', useCaseIds: ['two', 'one', 'moved', 'twice'], projectionIds: ['p'],
          subscriptionIds: ['s'], sagaIds: ['g'] },
        { id: 'b', useCaseIds: ['twice'], projectionIds: ['p'], subscriptionIds: ['s'], sagaIds: ['g'] },
      ],
      useCases: [{ id: 'one' }, { id: 'two' }, { id: 'moved', boundedContextId: 'b' }, { id: 'twice' }, { id: 'loose' }],
      projections: [{ id: 'p' }],
      subscriptions: [{ id: 's' }],
      sagas: [{ id: 'g' }],
      modules: [{ id: 'module', boundedContextId: 'b' }],
      services: [{ id: 'first', moduleIds: ['missing', 'module'] }, { id: 'second', moduleIds: ['module'] }],
    });
    const data = store.toData();
    const before = project(store);
    expect(before.boundedContexts).toMatchObject([
      { id: 'a', useCases: [{ id: 'one' }, { id: 'two' }] },
      { id: 'b', useCases: [{ id: 'moved' }, { id: 'twice' }], serviceId: 'first' },
    ]);
    expect(before.looseUseCases).toMatchObject([{ id: 'loose' }]);
    for (const list of [before.projections, before.sagas, before.subscriptions]) {
      expect(list?.[0].boundedContextId).toBe('a');
    }
    store.patch('useCases', 'one', { boundedContextId: 'b' });
    store.remove('services', 'first');
    store.removeFromList('boundedContexts', 'a', 'sagaIds', 'g');
    const changed = project(store);
    expect(changed.boundedContexts[1]).toMatchObject({
      useCases: [{ id: 'one' }, { id: 'moved' }, { id: 'twice' }], serviceId: 'second',
    });
    expect(changed.sagas?.[0].boundedContextId).toBe('b');
    store.replaceAll(data);
    expect(project(store)).toEqual(before);
  });

  it('orders configured fields first, ignores stale fields and retains the first config', () => {
    const model = project(ModelStore.from({
      models: [{ id: 'form', fields: [{ name: 'title' }, { id: 'b' }, { id: 'c' }] }],
      pages: [{ id: 'page', modelId: 'form', fieldConfigs: [
        { fieldId: 'b', label: 'First' }, { fieldId: 'missing' }, { fieldId: 'b', label: 'Last' }, { fieldId: 'c' },
      ] }],
    }));
    expect(model.pages?.[0].viewmodelFields).toMatchObject([{ id: 'b', label: 'First' }, { id: 'c' }, { id: 'title' }]);
  });
});

it('retains exact service ownership while a numeric YAML id is being corrected', () => {
  // Unsaved YAML can still contain a number even though the schema calls for strings.
  const store = ModelStore.from({
    boundedContexts: [{ id: 1 as unknown as string }, { id: '1' }],
    modules: [{ id: 'm', boundedContextId: 1 }],
    services: [{ id: 'service', moduleIds: ['m'] }],
  });
  const result = project(store);
  expect(result.boundedContexts.map(c => c.serviceId)).toEqual(['service', undefined]);
});
