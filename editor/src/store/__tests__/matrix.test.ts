import { describe, expect, it } from 'vitest';
import { matrix } from '../matrix.js';
import { ModelStore } from '../store.js';
import { whereUsed } from '../where-used.js';

const store = () => ModelStore.from({
  requirements: [
    { id: 'once', name: 'Paid once', resolvedByIds: ['inv'] },
    { id: 'fast', name: 'Fast', resolvedByIds: ['pay'] },
    { id: 'receipt', name: 'Receipt' },
  ],
  aggregates: [{ id: 'order', name: 'Order', invariants: [{ id: 'inv', name: 'PaidOnce' }],
    operations: [{ id: 'op-pay', name: 'charge', emits: 'orderpaid, Unknown' }, { id: 'op-cancel', name: 'cancel', emits: 'OrderCancelled' }] }],
  useCases: [
    { id: 'pay', name: 'PayOrder', description: 'OrderCancelled', steps: [{ id: 's', operationId: 'op-pay' }], scenarios: [{ id: 'sc', name: 'Twice', requirementIds: ['once'] }] },
    { id: 'list', name: 'ListOrders' },
  ],
  domainEvents: [{ id: 'paid', name: 'OrderPaid' }, { id: 'cancelled', name: 'OrderCancelled' }],
  subscriptions: [{ id: 'sub', name: 'OnPaid', eventName: 'OrderPaid' }],
} as never);
const marks = (row: string, column: string) => [...matrix(store(), row, column).marks].flatMap(([r, m]) => [...m].map(([c, by]) => `${r}-${c}<${by}`)).sort();

describe('matrix', () => {
  it('takes what either of the two says, also about a piece of the other', () => {
    expect(marks('requirements', 'useCases')).toEqual(['fast-pay<fast', 'once-pay<pay']);
    expect(marks('useCases', 'requirements')).toEqual(['pay-fast<fast', 'pay-once<pay']);
    expect(marks('requirements', 'aggregates')).toEqual(['once-order<once']);
  });
  it('an event is said by name, and what the operation emits counts for who calls it, not the rest', () => {
    expect(marks('aggregates', 'domainEvents')).toEqual(['order-cancelled<order', 'order-paid<order']);
    expect(marks('useCases', 'domainEvents')).toEqual(['pay-paid<pay']);
    expect(marks('subscriptions', 'domainEvents')).toEqual(['sub-paid<sub']);
  });
  it('a drawn «realizes» counts for the requirement, in that direction only, and says it is a drawing', () => {
    const drawn = ModelStore.from({
      requirements: [{ id: 'name', name: 'Ask' }, { id: 'greet', name: 'Greet' }, { id: 'other', name: 'Other' }],
      useCases: [{ id: 'uc', name: 'Hello', scenarios: [{ id: 's', name: 'Ana', requirementIds: ['greet'] }] }],
      archimateRelations: [{ id: 'r1', sourceId: 'uc', targetId: 'name', type: 'realization' }, { id: 'r2', sourceId: 'uc', targetId: 'other', type: 'influence' }],
    } as never);
    const m = matrix(drawn, 'requirements', 'useCases');
    const how = Object.fromEntries([...m.how].map(([row, on]) => [row, [...on.get('uc') ?? []]]));
    expect(how).toEqual({ name: ['drawn'], greet: ['scenario'] });
  });
  it('an element has nothing to do with itself', () => expect(marks('aggregates', 'aggregates')).toEqual([]));
  it('«where it is used» sees the names too', () => {
    expect(whereUsed(store(), 'paid').usedBy.map((u) => `${u.id}.${u.field}`).sort()).toEqual(['order.emits', 'sub.eventName']);
    expect(whereUsed(store(), 'order').uses.map((u) => u.id)).toEqual(['paid', 'cancelled']);
  });
});
