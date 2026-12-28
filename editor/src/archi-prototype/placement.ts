/**
 * What dropping something on a free-form view means. The hint shown while it is dragged and the
 * gesture itself both ask here, so what is announced is what happens. Also the room a box makes for
 * what it receives, and which elements only look as if they belonged. Testable without a DOM.
 */
import type { ModuxModel } from '../model.js';
import { mainModuleId } from '../store/legacy.js';

export interface PlacedBox { id: string; x: number; y: number; w: number; h: number }
export interface Named { id: string; label: string }

/** `belongs`: to a context. `part`: of a system. `deployed`: in a service. `nested`: a piece of another element. */
export type TieKind = 'belongs' | 'part' | 'deployed' | 'nested';
export interface Tie extends Named {
  how: TieKind;
  /** It already was so: dropping it here changes nothing. */
  now?: boolean;
  /** For `deployed`: the module that goes in the service. */
  moduleId?: string;
}
export interface Landing {
  /** The innermost box under the point that can hold things. */
  over?: Named & { kind: string };
  ties: Tie[];
}

export interface Dropped {
  /** Absent for something that does not exist yet. */
  id?: string;
  kind: string;
  /** It can belong to a bounded context. */
  scoped?: boolean;
  /** The context it belongs to now. */
  ownerId?: string;
  /** Kinds it is a piece of, when it is one. */
  pieceOf?: readonly string[];
}

export interface Where {
  model: ModuxModel;
  boxes: readonly PlacedBox[];
  kindOf(id: string): string | undefined;
  labelOf(id: string): string;
}

/** The boxes with a title and room for others. What they hold travels with them. */
export const HOLDERS: readonly string[] = ['system', 'deployment', 'component'];
const DRAWN_HOLDERS: readonly string[] = [...HOLDERS, 'area', 'external-system', 'ui-app', 'workflow'];

const covers = (b: PlacedBox, x: number, y: number) => Math.abs(x - b.x) < b.w / 2 && Math.abs(y - b.y) < b.h / 2;
const size = (b: PlacedBox) => b.w * b.h;

/** What sits inside a box, whether it belongs there or not: smaller, and with its centre in it. */
export const heldBy = (boxes: readonly PlacedBox[], id: string): PlacedBox[] => {
  const box = boxes.find((b) => b.id === id);
  return box ? boxes.filter((b) => b.id !== id && size(b) < size(box) && covers(box, b.x, b.y)) : [];
};

export function landing({ model, boxes, kindOf, labelOf }: Where, what: Dropped, x: number, y: number): Landing {
  const held = new Set(what.id ? heldBy(boxes, what.id).map((b) => b.id) : []);
  const under = boxes.filter((b) => b.id !== what.id && !held.has(b.id) && covers(b, x, y)).sort((a, b) => size(a) - size(b));
  const first = (kinds: readonly string[], ok = (_: string) => true) => under.find((b) => kinds.includes(kindOf(b.id) ?? '') && ok(b.id));
  const ties: Tie[] = [];
  const tie = (how: TieKind, id: string, now: boolean, moduleId?: string) =>
    ties.push({ how, id, label: labelOf(id), ...(now ? { now } : {}), ...(moduleId ? { moduleId } : {}) });

  if (what.pieceOf) {
    const box = first(what.pieceOf);
    if (box) tie('nested', box.id, what.ownerId === box.id);
  }
  if (what.kind === 'component' || what.kind === 'system') {
    const systems = model.systems ?? [];
    // never inside one of its own parts
    const above = (id?: string, seen: string[] = []): string[] => (id && !seen.includes(id) ? above(systems.find((s) => s.id === id)?.parentSystemId, [...seen, id]) : seen);
    const box = first(['system'], (id) => !what.id || !above(id).includes(what.id));
    const now = (what.kind === 'component' ? model.boundedContexts : systems).find((s) => s.id === what.id)?.parentSystemId;
    if (box) tie('part', box.id, now === box.id);
  }
  if (what.kind === 'component' || what.kind === 'module') {
    const box = first(['deployment']);
    if (box) {
      const deploys = model.services?.find((s) => s.id === box.id)?.moduleIds ?? [];
      const own = what.kind === 'module' ? [what.id ?? ''] : (model.modules ?? []).filter((x) => x.boundedContextId === what.id).map((x) => x.id);
      const main = what.kind === 'module' ? what.id : what.id && mainModuleId(what.id);
      tie('deployed', box.id, own.some((id) => deploys.includes(id)), main || undefined);
    }
  }
  if (what.scoped) {
    const box = first(['component']);
    if (box) tie('belongs', box.id, what.ownerId === box.id);
  }
  const over = first(what.pieceOf && ties.length ? what.pieceOf : DRAWN_HOLDERS);
  return { ties, ...(over ? { over: { id: over.id, label: labelOf(over.id), kind: kindOf(over.id)! } } : {}) };
}

/** Drawn inside something it could belong to, and does not. */
export function onlyDrawnIn(where: Where, what: Dropped & { id: string }): Named | undefined {
  const box = where.boxes.find((b) => b.id === what.id);
  return box && landing(where, { ...what, pieceOf: undefined }, box.x, box.y).ties.find((x) => !x.now);
}

/** The title of a box, and the border around what it holds. */
const TITLE = 34, EDGE = 16;

/**
 * Makes `parentId` hold `childId` with its own title and border in sight: the child moves in, and the
 * parent grows to the right and down when it is too small. What the parent is in grows too, and what
 * would end up covered steps aside.
 */
export function makeRoom<T extends PlacedBox>(boxes: readonly T[], childId: string, parentId: string, kindOf: Where['kindOf']): T[] {
  const get = (list: readonly T[], id: string) => list.find((b) => b.id === id);
  const child = get(boxes, childId), parent = get(boxes, parentId);
  if (!child || !parent) return [...boxes];
  // what it receives may be the larger of the two: it never counts as what is around
  const own = new Set([childId, ...heldBy(boxes, childId).map((b) => b.id)]);
  const around = boxes.filter((b) => b.id !== parentId && !own.has(b.id) && size(b) > size(parent) && HOLDERS.includes(kindOf(b.id) ?? '') && covers(b, parent.x, parent.y)).sort((a, b) => size(a) - size(b))[0];
  const left = parent.x - parent.w / 2, top = parent.y - parent.h / 2;
  const w = Math.max(parent.w, child.w + EDGE * 2), h = Math.max(parent.h, child.h + TITLE + EDGE);
  const between = (v: number, lo: number, hi: number) => Math.min(Math.max(v, lo), hi);
  const at = {
    x: between(child.x, left + EDGE + child.w / 2, left + w - EDGE - child.w / 2),
    y: between(child.y, top + TITLE + child.h / 2, top + h - EDGE - child.h / 2),
  };
  const grown = { ...parent, w, h, x: left + w / 2, y: top + h / 2 };
  const inside = new Set([...own, ...heldBy(boxes, parentId).map((b) => b.id)]);
  const holders = new Set(boxes.filter((b) => !own.has(b.id) && size(b) > size(parent) && covers(b, parent.x, parent.y)).map((b) => b.id));
  const carried = new Set([...own].filter((id) => id !== childId && id !== parentId));
  let next = boxes.map((b) => (b.id === parentId ? grown : b.id === childId ? { ...b, ...at }
    : carried.has(b.id) ? { ...b, x: b.x + at.x - child.x, y: b.y + at.y - child.y } : b));
  if (w > parent.w || h > parent.h) {
    const touches = (a: PlacedBox, b: PlacedBox) => Math.abs(a.x - b.x) < (a.w + b.w) / 2 && Math.abs(a.y - b.y) < (a.h + b.h) / 2;
    for (const b of boxes) {
      if (b.id === parentId || inside.has(b.id) || holders.has(b.id) || touches(b, parent) || !touches(b, grown)) continue;
      const right = b.x - b.w / 2 >= parent.x + parent.w / 2;
      const dx = right ? w - parent.w : 0, dy = right ? 0 : h - parent.h;
      const with_ = new Set([b.id, ...heldBy(boxes, b.id).map((x) => x.id)]);
      next = next.map((x) => (with_.has(x.id) ? { ...x, x: x.x + dx, y: x.y + dy } : x));
    }
    if (around) next = makeRoom(next, parentId, around.id, kindOf);
  }
  return next;
}

/** A free place inside a box for something of this size: in rows, or under everything it holds. */
export function spotInside(boxes: readonly PlacedBox[], parentId: string, w: number, h: number): { x: number; y: number } {
  const box = boxes.find((b) => b.id === parentId)!, held = heldBy(boxes, parentId), GAP = 16;
  const left = box.x - box.w / 2 + EDGE, right = box.x + box.w / 2 - EDGE, top = box.y - box.h / 2 + TITLE, bottom = box.y + box.h / 2 - EDGE;
  for (let y = top; y + h <= bottom; y += 10) for (let x = left; x + w <= right; x += 10)
    if (held.every((b) => Math.abs(b.x - x - w / 2) >= (b.w + w) / 2 + GAP / 2 || Math.abs(b.y - y - h / 2) >= (b.h + h) / 2 + GAP / 2)) return { x: x + w / 2, y: y + h / 2 };
  return { x: left + w / 2, y: Math.max(top, ...held.map((b) => b.y + b.h / 2 + GAP)) + h / 2 };
}

/** The box a new element goes in when nobody points: `spotInside` may be below it, so it grows first. */
export function growDown<T extends PlacedBox>(boxes: readonly T[], id: string, bottom: number): T[] {
  return boxes.map((b) => (b.id === id && b.y + b.h / 2 < bottom + EDGE ? { ...b, h: bottom + EDGE - (b.y - b.h / 2), y: (bottom + EDGE + b.y - b.h / 2) / 2 } : b));
}

/**
 * A new box dropped on loose pieces goes to a free place next to them, so that they do not hide its title.
 * On other boxes it stays where it was put: that is how one is drawn around them.
 */
export function besideOthers<T extends PlacedBox>(boxes: readonly T[], id: string, parentId: string, kindOf: Where['kindOf']): T[] {
  const box = boxes.find((b) => b.id === id)!, rest = boxes.filter((b) => b.id !== id);
  const under = heldBy(rest, parentId).filter((b) => Math.abs(b.x - box.x) < (b.w + box.w) / 2 && Math.abs(b.y - box.y) < (b.h + box.h) / 2);
  if (!under.length || under.some((b) => HOLDERS.includes(kindOf(b.id) ?? ''))) return [...boxes];
  const at = spotInside(rest, parentId, box.w, box.h);
  return growDown(boxes.map((b) => (b.id === id ? { ...b, ...at } : b)), parentId, at.y + box.h / 2);
}
