import { nested, type ModelStore } from '../store/store.js';

type ShapeRow = {
  path: string;
  target: string;
  label: string;
  kind: 'collection' | 'record' | 'reference' | 'entity';
  warning?: 'cycle' | 'missing' | 'depth';
  age?: number;
};

const text = (value: unknown) => typeof value === 'string' ? value : '';

/** Follow ownership only. An aggregate reference terminates a path, even if its model points back. */
export function aggregateShape(store: ModelStore, modelId: string) {
  const rows: ShapeRow[] = [];
  let remaining = 512;
  const walk = (model: string, prefix: string, ancestors: Set<string>) => {
    const stack = new Set(ancestors).add(model);
    for (const field of nested(store.get('models', model)?.fields)) {
      if (--remaining < 0) break;
      if (!field) continue;
      const reference = text(field.referenceAggregateId);
      const entity = text(field.entityId);
      const id = reference || entity || text(field.valueObjectId);
      if (!id) continue;
      const target = reference ? store.get('aggregates', id) ?? store.get('codeTables', id)
        : store.get(entity ? 'entities' : 'valueObjects', id);
      const next = text(target?.modelId);
      const collection = field.collection === true;
      const path = prefix + (text(field.name) || field.id) + (collection ? '[]' : '');
      const row: ShapeRow = {
        path, target: id, label: text(target?.name) || id,
        kind: reference ? 'reference' : collection ? 'collection' : entity ? 'entity' : 'record',
      };
      if (reference && typeof field.referenceMaxAgeSeconds === 'number') row.age = field.referenceMaxAgeSeconds;
      rows.push(row);
      if (!target) row.warning = 'missing';
      else if (!reference && (next || entity || target.type === 'RECORD')) {
        if (!store.has('models', next)) row.warning = 'missing';
        else if (stack.has(next)) row.warning = 'cycle';
        else if (stack.size >= 16) row.warning = 'depth';
        else walk(next, path + '.', stack);
      }
    }
  };
  walk(modelId, '', new Set());
  return { rows, truncated: remaining < 0 };
}
