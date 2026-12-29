/**
 * What is planned, or on its way out (docs/design/element-state.md): what says so itself, and what
 * is inside something that does. The same rule as `FutureElements.java` and `DeprecatedElements.java`,
 * for what is drawn.
 */
import { ROOT_TYPES, fieldsOf, rootDef } from './schema.js';
import type { ModelStore } from './store.js';

const OWNER = ['boundedContextId', 'ownerBoundedContextId', 'parentAggregateId', 'parentSystemId', 'parentExternalSystemId', 'publishedByExternalSystemId'];

export type ElementState = 'FUTURE' | 'DEPRECATED';

/** Whether the elements of a type have a state. */
export const hasState = (type: string): boolean => {
  const def = rootDef(type as never);
  return !!def && fieldsOf(def).some((f) => f.name === 'state' && f.kind === 'enum');
};

/** Whether the elements of a type can say the day they are withdrawn: what others depend on. */
export const hasSunset = (type: string): boolean => {
  const def = rootDef(type as never);
  return !!def && fieldsOf(def).some((f) => f.name === 'sunsetDate');
};

/** What an element says of itself: with the day it is withdrawn, it is on its way out. */
export const ownState = (e: Record<string, unknown> | undefined): ElementState | undefined =>
  (e?.state as ElementState | undefined) ?? (typeof e?.sunsetDate === 'string' && e.sunsetDate.trim() ? 'DEPRECATED' : undefined);

export function idsIn(store: ModelStore, state: ElementState): Set<string> {
  const all = ROOT_TYPES.flatMap((type) => [...store.all(type)].map((e) => ({ type, e: e as Record<string, unknown> & { id: string } })));
  const ids = new Set(all.filter(({ type, e }) => ownState(e) === state && hasState(type)).map(({ e }) => e.id));
  for (let before = -1; ids.size && before !== ids.size;) {
    before = ids.size;
    for (const { type, e } of all) {
      if (OWNER.some((f) => typeof e[f] === 'string' && ids.has(e[f] as string))) ids.add(e.id);
      if (type === 'boundedContexts' && ids.has(e.id))
        for (const [field, value] of Object.entries(e))
          if (field.endsWith('Ids') && field !== 'decisionIds' && Array.isArray(value)) value.forEach((id) => ids.add(String(id)));
    }
  }
  return ids;
}
