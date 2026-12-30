/**
 * Put together two versions of an element that started from the same one.
 *
 * Git merges lines; this merges what the lines say. An item of a list is known by its `id`, not by
 * where it is, so two people who each add something to the same list do not collide. What it cannot
 * know is never decided in silence: it comes back as a clash, for a person to choose.
 *
 * Rules and reasons: `docs/design/working-together.md`.
 */

import { normalize, type Element, type ModelStore, type TypeName } from './store.js';

/** Which side wins where both changed the same thing. */
export type Side = 'mine' | 'theirs';

export interface Clash {
  /** Where, from the element down: names where there are names. */
  path: string[];
  /** What each side says; absent when that side removed it. */
  mine?: unknown;
  theirs?: unknown;
  /** The two sides agree on what there is, but not on the order. */
  order?: boolean;
}

/** Lists that are executed or told in order: two new items in the same place need somebody to say which goes first. */
const SEQUENCES = new Set(['steps', 'then', 'else', 'body', 'actions', 'sentences', 'wizardSteps', 'messages']);

type Dict = Record<string, unknown>;
const isDict = (v: unknown): v is Dict => !!v && typeof v === 'object' && !Array.isArray(v);

/** Equal whatever the order of the fields: a file written by hand may list them differently. */
export function same(a: unknown, b: unknown): boolean {
  if (a === b) return true;
  if (Array.isArray(a) && Array.isArray(b)) return a.length === b.length && a.every((v, i) => same(v, b[i]));
  if (!isDict(a) || !isDict(b)) return false;
  const keys = Object.keys(a).filter((k) => a[k] !== undefined);
  return keys.length === Object.keys(b).filter((k) => b[k] !== undefined).length
    && keys.every((k) => b[k] !== undefined && same(a[k], b[k]));
}

/**
 * The three-way merge of one value. Every clash goes to `clashes` and takes the value of `prefer`,
 * so calling it again with the side somebody chose gives the result with everything else merged.
 */
export function merge(base: unknown, mine: unknown, theirs: unknown, clashes: Clash[],
  prefer: Side = 'mine', path: string[] = []): unknown {
  if (same(mine, theirs) || same(base, theirs)) return mine;
  if (same(base, mine)) return theirs;
  if (isDict(mine) && isDict(theirs)) {
    const from = isDict(base) ? base : {};
    const out: Dict = {};
    for (const key of new Set([...Object.keys(mine), ...Object.keys(theirs)])) {
      const value = merge(from[key], mine[key], theirs[key], clashes, prefer, [...path, key]);
      if (value !== undefined) out[key] = value;
    }
    return out;
  }
  const lists = [base, mine, theirs].map((v) => v ?? []);
  if (lists.every(Array.isArray)) {
    const merged = mergeLists(lists as unknown[][], clashes, prefer, path);
    if (merged) return merged.length ? merged : undefined;
  }
  clashes.push({ path, mine, theirs });
  return prefer === 'mine' ? mine : theirs;
}

/** By identity, or undefined when the items have none. */
function mergeLists(lists: unknown[][], clashes: Clash[], prefer: Side, path: string[]): unknown[] | undefined {
  const keyed = lists.map(byIdentity);
  if (keyed.some((k) => !k)) return undefined;
  const [base, mine, theirs] = keyed as Map<string, unknown>[];
  if (new Set([base, mine, theirs].flatMap((m) => [...m.values()].map(isDict))).size > 1) return undefined;

  const result = new Map<string, unknown>();
  for (const id of new Set([...mine.keys(), ...theirs.keys()])) {
    const was = base.get(id), here = mine.get(id), there = theirs.get(id);
    const value = merge(was, here, there, clashes, prefer, [...path, nameOf(here ?? there ?? was, id)]);
    if (value !== undefined) result.set(id, value);
  }

  // The order: of the side that moved things; the other side's new items go after the one they followed.
  const shared = [...base.keys()].filter((id) => mine.has(id) && theirs.has(id));
  const orderIn = (side: Map<string, unknown>) => [...side.keys()].filter((id) => shared.includes(id));
  const myMove = !same(orderIn(mine), shared), theirMove = !same(orderIn(theirs), shared);
  let clash = myMove && theirMove && !same(orderIn(mine), orderIn(theirs));
  const frame = clash ? (prefer === 'mine' ? mine : theirs) : theirMove && !myMove ? theirs : mine;
  const guest = frame === mine ? theirs : mine;
  const order = [...frame.keys()].filter((id) => result.has(id));
  const isNew = (id: string) => !guest.has(id) && !base.has(id);
  let previous: string | undefined;
  for (const id of guest.keys()) {
    if (!result.has(id)) continue;
    if (!order.includes(id)) {
      let at = previous === undefined ? 0 : order.indexOf(previous) + 1;
      const gap = at;
      while (at < order.length && isNew(order[at])) at++;
      if (at > gap && SEQUENCES.has(path.at(-1) ?? '')) {
        clash = true;
        if (guest === (prefer === 'mine' ? mine : theirs)) at = gap;
      }
      order.splice(at, 0, id);
    }
    previous = id;
  }
  if (clash) {
    const names = (side: Map<string, unknown>) => [...side].filter(([id]) => result.has(id)).map(([id, item]) => nameOf(item, id));
    clashes.push({ path, mine: names(mine), theirs: names(theirs), order: true });
  }
  return order.map((id) => result.get(id));
}

/** The items by `id`, or by themselves when they are plain values; undefined if that does not tell them apart. */
function byIdentity(list: unknown[]): Map<string, unknown> | undefined {
  const out = new Map<string, unknown>();
  for (const item of list) {
    const id = isDict(item) ? item.id : item;
    if (typeof id !== 'string' && typeof id !== 'number' || out.has(String(id))) return undefined;
    out.set(String(id), item);
  }
  return out;
}

const nameOf = (item: unknown, id: string): string =>
  isDict(item) && typeof item.name === 'string' && item.name ? item.name : id;

/** The model as it was last on disk. Elements are replaced, never edited in place: references are enough. */
export type Snapshot = Record<TypeName, Element[]>;

/** The elements this session changed since `base`. */
export function changedSince(base: Snapshot, mine: ModelStore): { type: TypeName; id: string; was?: Element }[] {
  const out: { type: TypeName; id: string; was?: Element }[] = [];
  for (const type of new Set([...Object.keys(base), ...mine.types()])) {
    const before = new Map((base[type] ?? []).map((e) => [e.id, e]));
    for (const e of mine.all(type)) {
      const was = before.get(e.id);
      if (was !== e && !same(was, e)) out.push({ type, id: e.id, was });
    }
    for (const was of before.values()) if (!mine.has(type, was.id)) out.push({ type, id: was.id, was });
  }
  return out;
}

/**
 * Bring this session's changes to the model that is now on disk. `disk` is changed only when it is
 * decided: with clashes and nobody having chosen a side yet, it is left as it was read.
 */
export function mergeInto(disk: ModelStore, base: Snapshot, mine: ModelStore, chosen?: Side): Clash[] {
  const clashes: Clash[] = [];
  const merged = changedSince(base, mine).map(({ type, id, was }) => {
    const here = mine.get(type, id), there = disk.get(type, id);
    const label = nameOf(here ?? there ?? was, id);
    return { type, id, there, value: merge(was, here, there, clashes, chosen, [label]) as Element | undefined };
  });
  if (clashes.length && !chosen) return clashes;
  for (const { type, id, there, value } of merged) {
    if (value === undefined) disk.remove(type, id);
    else if (!same(there, value)) disk.put(type, value);
  }
  return clashes;
}

/** The view document, the same way. */
export function mergeView<T extends object>(base: T, mine: T, disk: T, chosen?: Side): { view: T; clashes: Clash[] } {
  const clashes: Clash[] = [];
  const view = merge(normalize(base), normalize(mine), normalize(disk), clashes, chosen, []) as T;
  return { view, clashes };
}

/** «Loan › fields › dueDate › type», with what each side says. */
export function describeClash({ path, mine, theirs }: Clash, words: { removed: string; changed: string }):
  { where: string; mine: string; theirs: string } {
  const say = (v: unknown, other: unknown) => v === undefined ? words.removed
    : Array.isArray(v) && v.every((x) => typeof x !== 'object') ? v.join(', ')
    : typeof v === 'object' ? words.changed
    : other === undefined && path.length === 1 ? words.changed : String(v);
  return { where: path.join(' › '), mine: say(mine, theirs), theirs: say(theirs, mine) };
}
