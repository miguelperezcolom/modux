import { describe, expect, it } from 'vitest';
import { ModelStore } from '../../store/store.js';
import { project } from '../../store/project.js';
import { lifecycle, resolversOf } from '../lifecycle.js';

const view = { file: 'views/checkout.yaml', path: '/checkout', name: 'Checkout', memberIds: ['pay'] };
function example() {
  const store = new ModelStore();
  store.put('requirements', { id: 'one', name: 'Charge once', criterion: 'One receipt', resolvedByIds: ['pay'] });
  store.put('requirements', { id: 'two', name: 'Delay', criterion: ' ', resolvedByIds: ['adr'], evidence: 'load-7' });
  store.put('requirements', { id: 'three', name: 'Refund', resolvedByIds: ['gone'] });
  store.put('requirements', { id: 'four', name: 'Audit' });
  store.put('decisions', { id: 'adr', name: 'Send later' });
  store.put('functionalAnalyses', { id: 'first', name: 'Checkout', requirementIds: ['one', 'two', 'removed'] });
  store.put('functionalAnalyses', { id: 'second', name: 'Finance', requirementIds: ['one', 'three', 'four'] });
  store.put('functionalAnalyses', { id: 'other', name: 'Elsewhere', requirementIds: [] });
  store.put('hlas', { id: 'h', name: 'Payment', analysisIds: ['first', 'second'], decisionIds: ['adr'], views: [{ view: view.file }] });
  store.put('hlas', { id: 'other-h', name: 'Other', analysisIds: ['other'] });
  store.put('useCases', { id: 'pay', name: 'Pay', scenarios: [
    { id: 's', name: 'Retry', requirementIds: ['one', 'one'] }, { id: 't', name: 'Normal', requirementIds: ['one'] },
  ] });
  store.put('archimateRelations', { id: 'realize', sourceId: 'pay', targetId: 'one', type: 'realization' });
  return store;
}

describe('lifecycle trace', () => {
  it('preserves both analysis paths to a shared requirement without counting a resolver three times', () => {
    const model = project(example());
    const trace = lifecycle(model, 'design', 'h', [view]);
    expect(trace.rows.map(r => r.id)).toEqual(['one', 'two', 'removed', 'three', 'four']);
    expect(trace.rows[0].parents.map(a => a.id)).toEqual(['first', 'second']);
    expect(trace.rows[0].showing).toEqual([view]);
    expect(trace.rows[1].showing).toEqual([]);
    expect(trace.rows[0].links).toEqual([{ id: 'pay', name: 'Pay' }]);
    expect(trace.rows[0].scenarios.map(x => x.name)).toEqual(['Pay: Retry', 'Pay: Normal']);
    expect(trace.rows.map(r => r.gaps)).toEqual([[], ['criterion'], ['unknown'], ['unknown', 'criterion', 'evidence'], ['criterion', 'resolver', 'evidence']]);
    expect(lifecycle(model, 'requirement', 'one').designs.map(h => h.id)).toEqual(['h']);
    expect(lifecycle(model, 'analysis', 'first').rows.map(r => r.id)).toEqual(['one', 'two', 'removed']);
  });

  it('distinguishes an unavailable or unreadable view list from a known omission', () => {
    const m = project(example());
    for (const views of [null, [], [view]]) expect(lifecycle(m, 'design', 'h', views).rows[0].gaps).toEqual([]);
    const result = lifecycle(m, 'design', 'h', [{ ...view, memberIds: [] }]);
    expect(result.rows[0].gaps).toEqual(['outside']);
    expect(result.rows[1].gaps).toEqual(['criterion']); // explicitly cited decision
  });

  it('recognises a drawing and a scenario independently and refreshes after editing', () => {
    const store = example();
    store.put('requirements', { id: 'one', name: 'Charge once' });
    const first = project(store);
    expect(resolversOf(first, first.requirements!.find(r => r.id === 'one')!)).toEqual({ said: [], drawn: ['pay'], proving: [] });
    store.put('archimateRelations', { id: 'realize', sourceId: 'pay', targetId: 'one', type: 'flow' });
    const next = project(store);
    expect(resolversOf(next, next.requirements!.find(r => r.id === 'one')!)).toEqual({ said: [], drawn: [], proving: ['pay'] });
  });
});
