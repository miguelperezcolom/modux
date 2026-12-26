/** Who an element has to do with: what names it, and what it names, wherever in the model that is. */
import { namedIn } from './named.js';
import type { ModelStore } from './store.js';

/** One end of a relation: the element (and the piece of it, when it is one) and the field that says it. */
export interface Use { type: string; id: string; name: string; piece?: string; field: string }

const called = (x: Record<string, unknown>) => String(x.name ?? x.label ?? x.title ?? x.id);

export function whereUsed(store: ModelStore, id: string): { usedBy: Use[]; uses: Use[] } {
  const usedBy: Use[] = [], uses: Use[] = [];
  // where every id lives: an element, or a piece inside one
  const home = new Map<string, { type: string; id: string; name: string; piece?: string }>();
  type Node = Record<string, unknown>;
  const each = (value: unknown, visit: (node: Node) => void): void => {
    if (Array.isArray(value)) value.forEach((v) => each(v, visit));
    else if (value && typeof value === 'object') { visit(value as Node); Object.values(value).forEach((v) => each(v, visit)); }
  };
  for (const type of store.types()) for (const el of store.all(type)) each(el, (node) => {
    if (typeof node.id === 'string' && !home.has(node.id))
      home.set(node.id, { type, id: el.id, name: called(el), ...(node === el ? {} : { piece: called(node) }) });
  });
  const named = namedIn(store);
  const add = (to: Use[], use: Use) => {
    if (!to.some((x) => x.type === use.type && x.id === use.id && x.piece === use.piece && x.field === use.field)) to.push(use);
  };
  for (const type of store.types()) for (const el of store.all(type)) {
    /** `inside`: this node is the element asked about, or part of it. */
    const look = (node: Node, piece: string | undefined, inside: boolean): void => {
      const mine = inside || node.id === id;
      for (const [field, value] of Object.entries(node)) {
        if (field === 'id') continue;
        for (const v of Array.isArray(value) ? value : [value]) {
          if (typeof v === 'string') {
            for (const ref of home.has(v) ? [v] : v === id ? [id] : named(field, v)) {
              if (ref === id && !mine) add(usedBy, { type, id: el.id, name: called(el), piece, field });
              const other = mine && ref !== id ? home.get(ref) : undefined;
              if (other) add(uses, { ...other, field });
            }
          } else if (v && typeof v === 'object') {
            const inner = v as Node;
            look(inner, typeof inner.id === 'string' || inner.name ? called(inner) : piece, mine);
          }
        }
      }
    };
    look(el, undefined, false);
  }
  return { usedBy, uses };
}
