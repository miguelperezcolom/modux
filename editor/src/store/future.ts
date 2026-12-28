/**
 * What is planned and not there yet (docs/design/element-state.md): what says so itself, and what
 * is inside something that does. The same rule as `FutureElements.java`, for what is drawn.
 */
import { ROOT_TYPES, fieldsOf, rootDef } from './schema.js';
import type { ModelStore } from './store.js';

const OWNER = ['boundedContextId', 'ownerBoundedContextId', 'parentAggregateId', 'parentSystemId', 'parentExternalSystemId', 'publishedByExternalSystemId'];

/** Whether the elements of a type can be planned. */
export const canBePlanned = (type: string): boolean => {
  const def = rootDef(type as never);
  return !!def && fieldsOf(def).some((f) => f.name === 'state' && f.kind === 'enum');
};

export function futureIds(store: ModelStore): Set<string> {
  const all = ROOT_TYPES.flatMap((type) => [...store.all(type)].map((e) => ({ type, e: e as Record<string, unknown> & { id: string } })));
  const ids = new Set(all.filter(({ type, e }) => e.state === 'FUTURE' && canBePlanned(type)).map(({ e }) => e.id));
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
