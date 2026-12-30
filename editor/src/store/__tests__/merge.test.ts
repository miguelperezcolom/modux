import { describe, expect, it } from 'vitest';
import cases from './merge-cases.json';
import { changedSince, describeClash, merge, mergeInto, mergeView, type Clash } from '../merge.js';
import { ModelStore } from '../store.js';

interface Case { name: string; base?: unknown; mine: unknown; theirs: unknown; merged?: unknown; clashes?: string[]; keepMine?: unknown; keepTheirs?: unknown }
const or = (v: unknown) => v ?? undefined;
const run = (c: Case, side?: 'mine' | 'theirs', clashes: Clash[] = []) => ({ value: merge(or(c.base), or(c.mine), or(c.theirs), clashes, side), clashes });
const swap = (c: Case): Case => ({ ...c, mine: c.theirs, theirs: c.mine, keepMine: c.keepTheirs, keepTheirs: c.keepMine });

// The cases are data because `modux:merge`, in Java, has to pass the same ones.
describe('merging two versions of an element', () => {
  for (const c of cases as Case[]) {
    it(c.name, () => {
      const { value, clashes } = run(c);
      expect(clashes.map((x) => x.path.join('/'))).toEqual(c.clashes ?? []);
      if (!c.clashes) return expect(value).toEqual(or(c.merged));
      expect(run(c, 'mine').value).toEqual(or(c.keepMine));
      expect(run(c, 'theirs').value).toEqual(or(c.keepTheirs));
    });
    if (c.clashes) it(`${c.name}, seen from the other side`, () => {
      const other = swap(c);
      expect(run(other, 'mine').value).toEqual(or(other.keepMine));
      expect(run(other, 'theirs').value).toEqual(or(other.keepTheirs));
    });
  }
});

describe('bringing a session to the model on disk', () => {
  const data = () => ({ aggregates: [{ id: 'a', name: 'Loan' }, { id: 'b', name: 'Tool' }], boundedContexts: [{ id: 'c', aggregateIds: ['a', 'b'] }] });

  it('keeps what each side did to different elements, and says only what has to be written', () => {
    const base = ModelStore.from(data()).toData();
    const mine = ModelStore.from(base), disk = ModelStore.from(data());
    mine.put('aggregates', { id: 'x', name: 'Mine' });
    mine.addToList('boundedContexts', 'c', 'aggregateIds', 'x');
    mine.remove('aggregates', 'b');
    mine.removeFromList('boundedContexts', 'c', 'aggregateIds', 'b');
    disk.put('aggregates', { id: 'y', name: 'Theirs' });
    disk.addToList('boundedContexts', 'c', 'aggregateIds', 'y');
    disk.clearChanges();
    expect(mergeInto(disk, base, mine)).toEqual([]);
    expect(disk.all('aggregates').map((e) => e.id)).toEqual(['a', 'y', 'x']);
    expect(disk.get('boundedContexts', 'c')!.aggregateIds).toEqual(['a', 'x', 'y']);
    expect(disk.changes()).toEqual({
      written: [{ type: 'aggregates', id: 'x' }, { type: 'boundedContexts', id: 'c' }], deleted: [{ type: 'aggregates', id: 'b' }] });
  });

  it('touches nothing until somebody chooses', () => {
    const base = ModelStore.from(data()).toData();
    const mine = ModelStore.from(base), disk = ModelStore.from(data());
    mine.patch('aggregates', 'a', { name: 'Borrowing' });
    mine.patch('aggregates', 'b', { name: 'Instrument' });
    disk.patch('aggregates', 'a', { name: 'Lending' });
    disk.clearChanges();
    const [clash, ...more] = mergeInto(disk, base, mine);
    expect(more).toEqual([]);
    expect(describeClash(clash, { removed: '-', changed: '*' })).toEqual({ where: 'Borrowing › name', mine: 'Borrowing', theirs: 'Lending' });
    expect(disk.get('aggregates', 'b')!.name).toBe('Tool');
    mergeInto(disk, base, mine, 'theirs');
    expect(disk.all('aggregates').map((e) => e.name)).toEqual(['Lending', 'Instrument']);
  });

  it('sees no change in what was only loaded', () => {
    const store = ModelStore.from(data());
    expect(changedSince(store.toData(), store)).toEqual([]);
    expect(changedSince(data(), store)).toEqual([]);
  });

  it('merges a view: a box each, and the same box moved twice is a clash', () => {
    const at = (x: number, y = 0) => ({ x, y });
    const doc = (nodes: Record<string, { x: number; y: number }>) => ({ viewId: 'v', memberIds: Object.keys(nodes), geometry: { nodes } });
    const base = doc({ a: at(1) });
    expect(mergeView(base, doc({ a: at(5), b: at(2) }), doc({ a: at(1), c: at(3) })))
      .toEqual({ view: { viewId: 'v', memberIds: ['a', 'b', 'c'], geometry: { nodes: { a: at(5), b: at(2), c: at(3) } } }, clashes: [] });
    expect(mergeView(base, doc({ a: at(5) }), doc({ a: at(7) })).clashes.map((c) => c.path.join('/'))).toEqual(['geometry/nodes/a/x']);
  });
});
