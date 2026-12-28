import { describe, expect, it } from 'vitest';
import { applyAll } from '../apply.js';
import { canBePlanned, futureIds } from '../future.js';
import { ModelStore } from '../store.js';

const set = (type: string, id: string, field: string, value: unknown) => ({ kind: 'set-element-field' as const, type, id, path: [field], value });
const add = (type: string, id: string) => ({ kind: 'add-element' as const, type, id, name: id });

describe('what is planned', () => {
  it('is what says so and what is inside it, until it stops saying it', () => {
    const store = new ModelStore();
    applyAll(store, [add('boundedContexts', 'sales'), add('boundedContexts', 'loyalty'), add('useCases', 'pay'), add('useCases', 'earn'),
      set('boundedContexts', 'sales', 'useCaseIds', ['pay']), set('boundedContexts', 'loyalty', 'useCaseIds', ['earn'])] as never);
    expect(futureIds(store).size).toBe(0);
    applyAll(store, [set('boundedContexts', 'loyalty', 'state', 'FUTURE')] as never);
    expect([...futureIds(store)]).toEqual(expect.arrayContaining(['loyalty', 'earn']));
    expect(futureIds(store).has('pay') || futureIds(store).has('sales')).toBe(false);
    applyAll(store, [set('boundedContexts', 'loyalty', 'state', undefined), set('useCases', 'pay', 'state', 'FUTURE')] as never);
    expect([...futureIds(store)]).toEqual(['pay']);
  });
  it('is only for the elements somebody plans', () => {
    expect(['useCases', 'boundedContexts', 'aggregates', 'systems', 'pages', 'services'].every(canBePlanned)).toBe(true);
    expect(['models', 'decisions', 'notes'].some(canBePlanned)).toBe(false);
  });
});
