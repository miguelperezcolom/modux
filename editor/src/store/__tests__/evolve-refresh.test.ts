import { describe, expect, it } from 'vitest';
import { EditHistory } from '../../host/edit-history.js';
import { applyReview, linkedCriteria } from '../design-review.js';
import { evolveReview } from '../evolve-review.js';
import { ModelStore, nested } from '../store.js';

const edit = { field: 'criterion', value: 'Return the first receipt after a retry.' } as const;
const decision = { name: 'Retry', decision: 'Keep the key', rationale: 'Lost reply' };
const refresh = { targetId: 'once', refresh: true };
const old = 'One refund.';
const mirror = 'RF1 ' + old;
function setup() {
  return ModelStore.from({
    projects: [{ id: 'shop' }],
    requirements: [{ id: 'once', code: 'RF1', criterion: old, resolvedByIds: ['refund'], evidence: 'Report-1' }],
    functionalAnalyses: [{ id: 'af', name: 'Returns', requirementIds: ['once'], useCaseIds: ['other'] }],
    useCases: [{ id: 'refund', name: 'Refund', description: mirror, allowedRoles: ['cashier'],
      scenarios: [{ id: 'lost', requirementIds: ['once'], text: old },
        { id: 'executed', requirementIds: ['once'], when: { key: '1' }, result: { id: '1' } }] },
      { id: 'other', name: 'Change', description: mirror }],
    apis: [{ id: 'payments', operations: [
      { id: 'pay', targetUseCaseId: 'refund', path: '/pay', requestModelId: 'm', description: mirror },
      { id: 'unrelated', targetUseCaseId: 'other', description: mirror }] }],
    decisions: [{ id: 'earlier', name: 'Data', decision: 'Preserve the history', status: 'ACCEPTED' }],
    hlas: [{ id: 'h', name: 'Design', summary: 'Owner text', analysisIds: ['af'], decisionIds: ['earlier'] }],
  });
}

describe('Evolve artifact refresh', () => {
  it('previews every mirror and link as one undoable change, preserving authored and executable data', () => {
    const store = setup();
    const before = structuredClone(store.toData());
    const plan = evolveReview(store, { ...refresh, edit, decision });
    expect(store.toData()).toEqual(before);
    expect(store.changes()).toEqual({ written: [], deleted: [] });
    const text = plan.lines.join('\n');
    for (const fragment of ['[refund] · description', 'scenarios.lost.text', 'operations.pay.description',
      '[af] · useCaseIds', '[h] · decisionIds', 'previous evidence', 'executed', mirror, edit.value])
      expect(text).toContain(fragment);
    const history = new EditHistory<string>();
    history.record(history.step('view'), store, () => applyReview(store, plan));
    const updated = structuredClone(store.toData());
    const adr = store.all('decisions')[1];
    expect(adr).toMatchObject({ ...decision, rationale: expect.stringContaining(decision.rationale), status: 'PROPOSED', source: 'modux:target:once' });
    const expected = structuredClone(before);
    expected.decisions.push(adr);
    expected.hlas[0].decisionIds = ['earlier', adr.id];
    expected.functionalAnalyses[0].useCaseIds = ['other', 'refund'];
    expected.requirements[0].criterion = edit.value;
    expected.useCases[0].description = 'RF1 ' + edit.value;
    nested(expected.useCases[0].scenarios)[0].text = edit.value;
    nested(expected.apis[0].operations)[0].description = 'RF1 ' + edit.value;
    expect(updated).toEqual(expected);
    expect(evolveReview(store, refresh).commands).toEqual([]);
    history.undo(store, 'view');
    expect(store.toData()).toEqual(before);
    history.redo(store);
    expect(store.toData()).toEqual(updated);
  });

  it('requires an independent opt-in for missing descriptions and keeps the pre-edit criteria order', () => {
    const store = setup();
    store.patch('useCases', 'refund', { description: undefined });
    store.put('requirements', { id: 'later', code: 'RF2', criterion: 'Within a day.', resolvedByIds: ['refund'] });
    applyReview(store, evolveReview(store, refresh));
    expect(store.get('useCases','refund')?.description).toBeUndefined();
    const plan = evolveReview(store, { ...refresh, fillMissing: true });
    expect(plan.commands).toHaveLength(1);
    applyReview(store, plan);
    expect(store.get('useCases','refund')?.description).toBe(mirror + '\nRF2 Within a day.');
    applyReview(store, evolveReview(store, { ...refresh, edit }));
    expect(store.get('useCases','refund')?.description).toBe(linkedCriteria(store, 'refund'));
    expect(nested(store.get('apis','payments')?.operations)[0].description).toBe(mirror);
    expect(evolveReview(store, { ...refresh, fillMissing: true }).commands).toEqual([]);
  });

  it('does not silently fill empty text or extend the scope of an accepted design', () => {
    const store = setup();
    store.patch('requirements', 'once', { code: undefined, criterion: undefined });
    store.patch('useCases', 'refund', { description: '' });
    store.patch('hlas', 'h', { acceptance: 'Approved' });
    const plan = evolveReview(store, { ...refresh, edit });
    expect(plan.lines.join('\n')).toContain('Confirm scope of AF');
    applyReview(store, plan);
    expect(store.get('functionalAnalyses','af')?.useCaseIds).toEqual(['other']);
    expect(store.get('useCases','refund')?.description).toBeUndefined();
    applyReview(store, evolveReview(store, { ...refresh, fillMissing:true }));
    expect(store.get('useCases','refund')?.description).toBe(edit.value);
  });

  it('keeps a compact criteria mirror in sync when a second requirement has no text', () => {
    const store = setup();
    store.put('requirements', { id: 'later', resolvedByIds: ['refund'] });
    applyReview(store, evolveReview(store, { ...refresh, edit }));
    expect(store.get('useCases','refund')?.description).toBe('RF1 ' + edit.value);
  });

  it('preserves custom wording, linked external APIs and published design records', () => {
    const store = setup();
    store.patch('useCases','refund', { description: 'Custom', scenarios: [
      { id: 'lost', requirementIds: ['once'], text: 'Authored scenario' }] });
    store.patch('functionalAnalyses','af', { outOfScope: 'Refunds' });
    store.patch('hlas','h', { acceptance: 'Previous approval' });
    const plan = evolveReview(store, { ...refresh, edit, decision, fillMissing: true });
    expect(plan.lines.join('\n')).toContain('Choose an HLA');
    const before = structuredClone(store.toData());
    applyReview(store, plan);
    before.requirements[0].criterion = edit.value;
    before.decisions.push(store.all('decisions')[1]);
    expect(store.toData()).toEqual(before);
    store.patch('apis', 'payments', { publishedByExternalSystemId: 'bank', operations: [
      { id: 'pay', targetUseCaseId: 'refund', description: 'Custom' }] });
    applyReview(store, evolveReview(store, { targetId: 'refund', edit: { field: 'description', value: 'New' }, refresh: true }));
    expect(nested(store.get('apis','payments')?.operations)[0].description).toBe('Custom');
  });

  it('does not select between overlapping scopes or HLA revisions, and honors an explicit selection', () => {
    const store = setup();
    store.put('functionalAnalyses', { id: 'second', requirementIds: ['once'] });
    store.put('hlas', { id: 'revision', analysisIds: ['af'] });
    const plan = evolveReview(store, { ...refresh, decision });
    for (const line of ['AF [af]', 'AF [second]', 'Choose an HLA']) expect(plan.lines.join('\n')).toContain(line);
    expect(plan.commands.every(c => c.type === 'decisions')).toBe(true);
    applyReview(store, evolveReview(store, { ...refresh, decision: { ...decision, hlaId: 'revision' } }));
    expect(store.get('hlas','h')?.decisionIds).toEqual(['earlier']);
    expect(store.get('hlas','revision')?.decisionIds).toEqual([store.all('decisions')[1].id]);
  });

  it('refreshes only an exact API description mirror for a direct case edit', () => {
    const store = setup();
    const update = { field: 'description', value: 'Provide a receipt' } as const;
    const plan = evolveReview(store, { targetId: 'refund', refresh: true, edit: update });
    const expected = structuredClone(store.toData());
    expected.useCases[0].description = update.value;
    nested(expected.apis[0].operations)[0].description = update.value;
    applyReview(store, plan);
    expect(store.toData()).toEqual(expected);
  });

  it('leaves a missing description empty when a requirement has no criterion', () => {
    const store = setup();
    store.patch('requirements', 'once', { criterion: undefined });
    store.patch('useCases', 'refund', { description: undefined });
    applyReview(store, evolveReview(store, { ...refresh, fillMissing: true }));
    expect(store.get('useCases','refund')?.description).toBeUndefined();
  });

  it('rejects stale refreshes, ambiguous links and malformed data before writing anything', () => {
    const store = setup();
    const plan = evolveReview(store, { ...refresh, edit });
    store.patch('useCases', 'refund', { description: 'Concurrent edit' });
    expect(() => applyReview(store, plan)).toThrow('catalog changed');
    expect(store.get('requirements','once')?.criterion).toBe(old);
    store.patch('functionalAnalyses','af', { useCaseIds: 'other' });
    expect(() => evolveReview(store, { ...refresh, edit })).toThrow('Check links');
    store.put('models', { id: 'm', fields: [{ id: 'refund' }] });
    expect(() => evolveReview(store, { ...refresh, edit })).toThrow('ambiguous');
    expect(store.get('useCases','refund')?.description).toBe('Concurrent edit');
  });
});
