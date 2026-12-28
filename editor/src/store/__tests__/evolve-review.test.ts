import { describe, expect, it } from 'vitest';
import { applyReview } from '../design-review.js';
import { evolveReview, type Evolution } from '../evolve-review.js';
import { ModelStore } from '../store.js';

const decision = { name: 'ADR-02', decision: 'Keep one receipt', rationale: 'Never charge twice' };
const edit = { field: 'criterion', value: 'Return the same receipt\nfor a repeated request.' } as const;

function setup() {
  return ModelStore.from({
    projects: [{ id: 'shop', name: 'Shop' }],
    decisions: [{ id: 'old', name: 'ADR-01', decision: 'Charge on confirmation', status: 'ACCEPTED' }],
    requirements: [{ id: 'r', name: 'Sale', code: 'RF-1', resolvedByIds: ['sell'], criterion: 'Charge once.', evidence: 'Run 12' }],
    useCases: [{ id: 'sell', name: 'Sell', decisionIds: ['old'], description: 'Original\ntext', steps: [{ id: 's', name: 'Check' }],
      allowedRoles: ['sales'], exposedAsRest: true, restPath: '/sell', permissionId: 'sell' }],
    pages: [{ id: 'screen', name: 'Receipt', title: 'Sale' }],
    services: [{ id: 'backend', name: 'Sales', database: 'Orders' }],
    models: [{ id: 'input', name: 'SaleInput', fields: [{ id: 'f', name: 'quantity', type: 'integer' }] }],
    hlas: [{ id: 'h', name: 'Design', decisionIds: ['old'], revision: 'v1', views: [{ view: 'Sales', comment: 'Keep' }],
      governance: 'CHG-01', acceptance: 'Review at release' }],
  });
}

describe('Evolve review', () => {
  it('previews a single criterion and keeps all other fields, including the use case description', () => {
    const store = setup();
    const before = structuredClone(store.toData());
    const input = { targetId: 'r', edit };
    const review = evolveReview(store, input);
    expect(evolveReview(store, input)).toEqual(review);
    expect(store.toData()).toEqual(before);
    expect(store.changes().written).toEqual([]);
    expect(review.lines.join('\n')).toContain('Charge once.');
    expect(review.lines.join('\n')).toContain(edit.value);
    expect(review.commands).toHaveLength(1);
    applyReview(store, review);
    before.requirements[0].criterion = edit.value;
    expect(store.toData()).toEqual(before);
    expect(() => applyReview(store, review)).toThrow('catalog changed');
  });

  it('adds one proposed decision, linking the case and HLA without replacing either history', () => {
    const store = setup();
    const before = structuredClone(store.toData());
    const review = evolveReview(store, { targetId: 'sell', edit: { field: 'description', value: 'Confirm the sale' },
      decision: { ...decision, hlaId: 'h' } });
    expect(store.toData()).toEqual(before);
    applyReview(store, review);
    const adr = store.all('decisions')[1];
    expect(adr).toEqual({ ...decision, id: expect.any(String), status: 'PROPOSED', projectId: 'shop' });
    for (const value of ['Original\ntext', 'Confirm the sale', 'PROPOSED', ...Object.values(decision), adr.id, 'Design'])
      expect(review.lines.join('\n')).toContain(value);
    before.decisions.push(adr);
    before.useCases[0].description = 'Confirm the sale';
    before.useCases[0].decisionIds = ['old', adr.id];
    before.hlas[0].decisionIds = ['old', adr.id];
    expect(store.toData()).toEqual(before);
  });

  it.each([['r', 'Sale'], ['f', 'quantity'], ['screen', 'Receipt'], ['infra:database:Orders', 'Orders']])(
    'records only the ADR for a catalog target with no decision links (%s)', (targetId, label) => {
      const store = setup();
      const before = structuredClone(store.toData());
      const review = evolveReview(store, { targetId, decision });
      applyReview(store, review);
      const adr = store.all('decisions')[1];
      expect(adr.source).toBe('modux:target:' + targetId);
      expect(review.lines.join('\n')).toContain(adr.source);
      expect(adr.rationale).toBe('Target: ' + targetId + ' · ' + label + '\n' + decision.rationale);
      expect(review.lines.join('\n')).toContain(adr.rationale);
      before.decisions.push(adr);
      expect(store.toData()).toEqual(before);
    });

  it('rejects invalid proposals without partially editing the catalog', () => {
    const store = setup();
    const before = structuredClone(store.toData());
    const bad: Evolution[] = [
      { targetId: 'r' }, { targetId: 'missing', decision }, { targetId: 'shop', decision },
      { targetId: 'sell', edit }, { targetId: 'r', edit: { field: 'description', value: 'No' } },
      { targetId: 'screen', edit: { field: 'description', value: 'No' } },
      { targetId: 'sell', edit: { field: 'permissionId', value: 'No' } } as unknown as Evolution,
      { targetId: 'r', edit: { ...edit, value: ' ' } }, { targetId: 'r', edit: { ...edit, value: 'Charge once.' } },
      ...[{ name: 'adr-01' }, { name: ' ' }, { decision: '' }, { rationale: '' }, { hlaId: 'missing' }].map(patch =>
        ({ targetId: 'r', edit, decision: { ...decision, ...patch } })),
    ];
    for (const input of bad) expect(() => evolveReview(store, input)).toThrow();
    expect(store.toData()).toEqual(before);
    expect(store.changes()).toEqual({ written: [], deleted: [] });
  });

  it('rejects repeated IDs even when the projection collapses nested pieces', () => {
    const store = setup();
    store.put('models', { id: 'other', fields: [{ id: 'f' }, { id: 'sell' }] });
    for (const targetId of ['f', 'sell']) expect(() => evolveReview(store, { targetId, decision })).toThrow('Ambiguous');
  });

  it('never applies a stale preview or silently converts malformed decision references', () => {
    const store = setup();
    const input = { targetId: 'sell', decision: { ...decision, hlaId: 'h' } };
    const review = evolveReview(store, input);
    store.patch('hlas', 'h', { decisionIds: 'old' });
    expect(() => applyReview(store, review)).toThrow('catalog changed');
    expect(() => evolveReview(store, input)).toThrow('decision links');
    expect(store.all('decisions')).toHaveLength(1);
    expect(store.get('hlas', 'h')?.decisionIds).toBe('old');
  });
});
