import { describe, expect, it } from 'vitest';
import type { ModuxModel } from '../../model.js';
import { project } from '../../store/project.js';
import { ModelStore } from '../../store/store.js';
import { detailRows, freeInColumn, openBox, relatedTo, rowsThatFit, viewEdges } from '../view-edges.js';

/** One use case, opened from a menu, with its two models and the mapping between them. */
function greeting(patch: { output?: string } = {}): ModuxModel {
  const s = new ModelStore();
  const put = (type: string, el: Record<string, unknown>) => s.put(type, el as never);
  put('boundedContexts', { id: 'bc', name: 'Greetings', useCaseIds: ['uc'] });
  put('useCases', {
    id: 'uc', name: 'Greet', inputModelId: 'in', outputModelId: patch.output ?? 'out',
    steps: [{ id: 's1', name: 'compose', type: 'ApplyModelMapping', modelMappingId: 'mm' }],
  });
  put('models', { id: 'in', name: 'GreetInput', fields: [{ id: 'f', name: 'name', basicType: true, type: 'string' }] });
  put('models', { id: 'out', name: 'Greeting', fields: [] });
  put('modelMappings', { id: 'mm', name: 'InputToGreeting', sourceModelId: 'in', targetModelId: 'out' });
  put('uiAdapters', {
    id: 'ui', name: 'Hello',
    menuItems: [{ id: 'm1', label: 'More', children: [{ id: 'm2', label: 'Greet', useCaseId: 'uc' }, { id: 'm3', label: 'Again', useCaseId: 'uc' }] }],
  });
  put('pages', { id: 'pg', name: 'Page', toolbar: [{ id: 'b', label: 'Send', useCaseId: 'uc' }] });
  return project(s);
}
const shown = (...ids: string[]) => new Map(ids.map((id) => [id, null]));
const line = (m: ModuxModel, ids: string[], from: string, to: string) =>
  viewEdges(m, shown(...ids)).filter((e) => e.sourceId === from && e.targetId === to);

describe('the lines a view derives from the model', () => {
  it('joins an app with the use case its menu fires, once, naming every entry', () => {
    expect(line(greeting(), ['ui', 'uc'], 'ui', 'uc')).toMatchObject([{ kind: 'triggering', label: 'Greet, Again' }]);
  });
  it('joins a page with the use case of its button', () => {
    expect(line(greeting(), ['pg', 'uc'], 'pg', 'uc')).toMatchObject([{ kind: 'triggering', label: 'Send' }]);
  });
  it('points the arrow at the use case for its input and at the model for its output', () => {
    const [input] = line(greeting(), ['uc', 'in', 'out'], 'uc', 'in');
    const [output] = line(greeting(), ['uc', 'in', 'out'], 'uc', 'out');
    expect(input).toMatchObject({ kind: 'access', markerStart: 'open-arrow' });
    expect(input.markerEnd).toBeUndefined();
    expect(output).toMatchObject({ kind: 'access', markerEnd: 'open-arrow' });
    expect(output.markerStart).toBeUndefined();
  });
  it('draws one line when the input and the output are the same model', () => {
    expect(line(greeting({ output: 'in' }), ['uc', 'in'], 'uc', 'in')).toMatchObject([{ markerStart: 'open-arrow', markerEnd: 'open-arrow' }]);
  });
  it('draws a mapping as a named line between its models', () => {
    expect(line(greeting(), ['in', 'out'], 'in', 'out')).toMatchObject([{ id: 'mapping:mm', label: 'InputToGreeting' }]);
  });
  it('draws nothing towards what the view does not show', () => {
    expect(viewEdges(greeting(), shown('uc'))).toEqual([]);
  });
  it('keeps the composition line only when the child is outside its context', () => {
    const at = (x: number) => new Map([['bc', { x: 0, y: 0, w: 240, h: 130 }], ['uc', { x, y: 0, w: 120, h: 55 }]]);
    expect(viewEdges(greeting(), at(0))).toEqual([]);
    expect(viewEdges(greeting(), at(400))).toMatchObject([{ kind: 'composition' }]);
  });
});

describe('contents', () => {
  const contract = () => project(ModelStore.from({
    boundedContexts: [{ id: 'bc', name: 'Fleet', aggregateIds: ['agg'] }],
    aggregates: [{ id: 'agg', name: 'Contract', modelId: 'm' }],
    models: [{ id: 'm', name: 'Contract', fields: [
      { id: 'f1', name: 'signed', type: 'file', contentTypeId: 'ct' }, { id: 'f2', name: 'annex', type: 'file', contentTypeId: 'ct' },
      { id: 'f3', name: 'number', type: 'string' }] }],
    contentTypes: [{ id: 'ct', name: 'Signed contract', boundedContextId: 'bc', contentStoreId: 'cs' }],
    contentStores: [{ id: 'cs', name: 'Documents' }],
  } as never));
  it('go from the model that holds them to the store that keeps them', () => {
    expect(viewEdges(contract(), shown('m', 'ct', 'cs'))).toMatchObject([
      { sourceId: 'm', targetId: 'ct', label: 'signed, annex' }, { sourceId: 'ct', targetId: 'cs' }]);
  });
  it('go from the aggregate when its model is not on the view', () => {
    expect(viewEdges(contract(), shown('agg', 'ct'))).toMatchObject([{ sourceId: 'agg', targetId: 'ct' }]);
  });
  it('are composed by their context', () => {
    expect(viewEdges(contract(), shown('bc', 'ct'))).toMatchObject([{ sourceId: 'bc', targetId: 'ct', kind: 'composition' }]);
  });
});

describe('what an element is related to', () => {
  it('tells what leads to it from what it leads to', () => {
    const { sources, targets } = relatedTo(greeting(), 'uc');
    expect(sources.sort()).toEqual(['bc', 'pg', 'ui']);
    expect(targets.sort()).toEqual(['in', 'out']);
  });
});

describe('the detail of a box', () => {
  it('lists fields, menu entries and steps', () => {
    const m = greeting();
    expect(detailRows(m, 'in')).toEqual(['name: string']);
    expect(detailRows(m, 'ui')).toEqual(['More', '\u00a0\u00a0Greet', '\u00a0\u00a0Again']);
    expect(detailRows(m, 'uc')).toEqual(['1. compose']);
    expect(detailRows(m, 'bc')).toEqual([]);
  });
  it('grows the box to fit its rows and keeps its top-left corner', () => {
    const rows = ['a', 'b', 'c', 'd'];
    const b = openBox({ x: 100, y: 100, w: 120, h: 55 }, rows);
    expect(rowsThatFit(b.h)).toBeGreaterThanOrEqual(rows.length);
    expect([b.x - b.w / 2, b.y - b.h / 2]).toEqual([40, 72.5]);
  });
});

describe('finding room in a column', () => {
  const box = (x: number, y: number) => ({ x, y, w: 100, h: 50 });
  it('stays put when there is room', () => {
    expect(freeInColumn(box(0, 0), [box(500, 0)])).toBe(0);
  });
  it('goes to the nearest free height, past every box in the way', () => {
    expect(freeInColumn(box(0, 0), [box(0, 10)])).toBe(-64);
    expect(freeInColumn(box(0, 0), [box(0, 10), box(0, -64)])).toBe(84);
  });
});

describe('functional analysis traceability', () => {
  it('shows each visible resolver once, preferring an explicit realization', () => {
    const m = project(ModelStore.from({
      requirements: [{ id: 'r', name: 'Paid once', resolvedByIds: ['pay', 'pay', 'audit', 'other'] }],
      archimateRelations: [{ id: 'proof', sourceId: 'audit', targetId: 'r', type: 'realization' }],
    }));
    expect(viewEdges(m, shown('pay', 'audit', 'r'))).toMatchObject([
      { id: 'ar:proof', kind: 'realization' },
      { id: 'resolves:pay->r', kind: 'realization', markerEnd: 'hollow-triangle', dashed: true },
    ]);
    expect(viewEdges(m, shown('pay'))).toEqual([]);
  });
});
