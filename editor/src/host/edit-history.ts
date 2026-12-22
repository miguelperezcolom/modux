/**
 * Undo/redo for a view opened on the model.
 *
 * One gesture touches two documents: the VIEW (what it shows and where) and the MODEL (the
 * elements themselves). Creating an element adds it to both; dropping it inside a context moves it
 * in one and changes its owner in the other. So a step holds both sides, and undo takes back the
 * whole gesture.
 *
 * The view side is a snapshot: it belongs to this editor alone. The model side is a DIFF — only the
 * elements the gesture touched — because the model is shared: another view may have changed other
 * elements since, and undoing here must not revert them. If one of OUR elements was changed
 * elsewhere, undo refuses instead of overwriting that work.
 */

import type { Changes, Element, ModelStore, TypeName } from '../store/store.js';

interface ElementChange { type: TypeName; id: string; before?: Element; after?: Element }

export interface Step<V> {
  /** The view as it was before the gesture. */
  readonly before: V;
  /** The view it was undone from, for redo. */
  after?: V;
  /** The elements the gesture changed, by `type/id`. */
  readonly model: Map<string, ElementChange>;
  /** Consecutive steps with the same key, close in time, are one (typing a name, dragging a colour). */
  mergeKey?: string;
  touchedAt: number;
}

/** An element of the step was changed from somewhere else since: undoing would overwrite that. */
export class UndoConflict extends Error {}

const LIMIT = 100;
const MERGE_WINDOW_MS = 1000;

const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b);

export class EditHistory<V> {
  private past: Step<V>[] = [];
  private future: Step<V>[] = [];
  /** The step of the gesture being dispatched right now. */
  private open: Step<V> | null = null;

  /** `now` is injectable for the tests. */
  constructor(private readonly now: () => number = () => Date.now()) {}

  /**
   * The step an edit belongs to. A gesture emits all its edits synchronously, so everything that
   * arrives before the current task ends goes in one step. `view` is the view BEFORE the edit.
   */
  step(view: V, mergeKey?: string): Step<V> {
    const at = this.now();
    if (this.open) {
      if (this.open.mergeKey !== mergeKey) this.open.mergeKey = undefined;
      this.open.touchedAt = at;
      return this.open;
    }
    this.future = [];
    const last = this.past.at(-1);
    let step: Step<V>;
    if (mergeKey && last?.mergeKey === mergeKey && at - last.touchedAt <= MERGE_WINDOW_MS) {
      step = last;
      step.touchedAt = at;
    } else {
      step = { before: structuredClone(view), model: new Map(), mergeKey, touchedAt: at };
      this.past = [...this.past, step].slice(-LIMIT);
    }
    this.open = step;
    queueMicrotask(() => { this.open = null; });
    return step;
  }

  /** Run `edit` on the store and note in `step` what each element it touched was and became. */
  record(step: Step<V>, store: ModelStore, edit: () => Changes): void {
    const prior = store.toData();
    const { written, deleted } = edit();
    for (const { type, id } of [...written, ...deleted]) {
      const key = `${type}/${id}`;
      const known = step.model.get(key);
      const before = known ? known.before : prior[type]?.find((e) => e.id === id);
      const after = store.get(type, id);
      if (same(before, after)) step.model.delete(key);
      else step.model.set(key, { type, id, before, after });
    }
  }

  /** Take back the last step. Returns the view to show, or null when there is nothing to undo. */
  undo(store: ModelStore, view: V): V | null {
    let step = this.past.at(-1);
    // a refused command or a drag that ended where it began leaves a step with nothing in it
    while (step && !step.model.size && same(step.before, view)) {
      this.past = this.past.slice(0, -1);
      step = this.past.at(-1);
    }
    if (!step) return null;
    this.restore(store, step, 'after', 'before');
    step.after = structuredClone(view);
    step.mergeKey = undefined;
    this.past = this.past.slice(0, -1);
    this.future = [step, ...this.future];
    const previous = this.past.at(-1);
    if (previous) previous.mergeKey = undefined; // what is typed next is a new step
    return structuredClone(step.before);
  }

  redo(store: ModelStore): V | null {
    const step = this.future[0];
    if (!step) return null;
    this.restore(store, step, 'before', 'after');
    this.future = this.future.slice(1);
    this.past = [...this.past, step];
    return structuredClone(step.after!);
  }

  clear(): void {
    this.past = [];
    this.future = [];
    this.open = null;
  }

  private restore(store: ModelStore, step: Step<V>, from: 'before' | 'after', to: 'before' | 'after'): void {
    const changes = [...step.model.values()];
    // all or nothing: look at every element before touching any
    for (const c of changes) {
      if (!sameElement(store.get(c.type, c.id), c[from])) throw new UndoConflict(`${c.type}/${c.id}`);
    }
    for (const c of changes) {
      const target = c[to];
      if (target) store.put(c.type, target);
      else store.remove(c.type, c.id);
    }
  }
}

/** Equal whatever the order of the fields: an element reloaded from disk may list them differently. */
function sameElement(a: unknown, b: unknown): boolean {
  return JSON.stringify(sorted(a)) === JSON.stringify(sorted(b));
}

function sorted(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(sorted);
  if (value && typeof value === 'object') {
    return Object.fromEntries(Object.entries(value).sort(([x], [y]) => (x < y ? -1 : 1)).map(([k, v]) => [k, sorted(v)]));
  }
  return value;
}
