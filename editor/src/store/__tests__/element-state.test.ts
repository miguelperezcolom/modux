import { describe, expect, it } from 'vitest';
import { applyAll } from '../apply.js';
import { hasState, hasSunset, idsIn } from '../element-state.js';
import { ModelStore } from '../store.js';

const set = (type: string, id: string, field: string, value: unknown) => ({ kind: 'set-element-field' as const, type, id, path: [field], value });
const add = (type: string, id: string) => ({ kind: 'add-element' as const, type, id, name: id });

describe('the state of an element', () => {
  it('is what says so and what is inside it, until it stops saying it', () => {
    const store = new ModelStore();
    applyAll(store, [add('boundedContexts', 'sales'), add('boundedContexts', 'loyalty'), add('useCases', 'pay'), add('useCases', 'earn'),
      set('boundedContexts', 'sales', 'useCaseIds', ['pay']), set('boundedContexts', 'loyalty', 'useCaseIds', ['earn'])] as never);
    expect(idsIn(store, 'FUTURE').size).toBe(0);
    applyAll(store, [set('boundedContexts', 'loyalty', 'state', 'FUTURE')] as never);
    expect([...idsIn(store, 'FUTURE')]).toEqual(expect.arrayContaining(['loyalty', 'earn']));
    expect(idsIn(store, 'FUTURE').has('pay') || idsIn(store, 'FUTURE').has('sales')).toBe(false);
    applyAll(store, [set('boundedContexts', 'loyalty', 'state', undefined), set('useCases', 'pay', 'state', 'FUTURE')] as never);
    expect([...idsIn(store, 'FUTURE')]).toEqual(['pay']);
    applyAll(store, [set('boundedContexts', 'sales', 'state', 'DEPRECATED')] as never);
    expect([...idsIn(store, 'DEPRECATED')].sort()).toEqual(expect.arrayContaining(['pay', 'sales']));
  });
  it('is on its way out with the day it is withdrawn', () => {
    const store = new ModelStore();
    applyAll(store, [add('useCases', 'pay'), set('useCases', 'pay', 'sunsetDate', '2027-06-30')] as never);
    expect([...idsIn(store, 'DEPRECATED')]).toEqual(['pay']);
    applyAll(store, [set('useCases', 'pay', 'sunsetDate', undefined)] as never);
    expect(idsIn(store, 'DEPRECATED').size).toBe(0);
    expect(['useCases', 'apis', 'domainEvents', 'integrationEvents'].every(hasSunset)).toBe(true);
    expect(['aggregates', 'services'].some(hasSunset)).toBe(false);
  });
  it('is only for the elements with a life of their own', () => {
    expect(['useCases', 'boundedContexts', 'aggregates', 'systems', 'pages', 'services'].every(hasState)).toBe(true);
    expect(['models', 'decisions', 'notes'].some(hasState)).toBe(false);
  });
});
