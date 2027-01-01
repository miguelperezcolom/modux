import { expect, it } from 'vitest';
import { ModelStore } from '../../store/store.js';
import { aggregateShape } from '../aggregate-shape.js';

it('distinguishes ownership, repeated record paths and terminal references', () => {
  const store = ModelStore.from({
    models: [{ id: 'root', fields: [
      { name: 'lines', entityId: 'item', collection: true },
      { name: 'shipping', valueObjectId: 'addr' },
      { name: 'billing', valueObjectId: 'addr' },
      { name: 'buyer', referenceAggregateId: 'customer', referenceMaxAgeSeconds: 60 },
    ] }, { id: 'line', fields: [{ name: 'lots', entityId: 'item', collection: true }] },
    { id: 'address', fields: [{ name: 'zip', valueObjectId: 'missing' }] }],
    entities: [{ id: 'item', name: 'Item', modelId: 'line' }],
    valueObjects: [{ id: 'addr', modelId: 'address' }],
    aggregates: [{ id: 'customer', modelId: 'root' }],
  });
  const result = aggregateShape(store, 'root');
  expect(result.rows).toMatchObject([
    { path: 'lines[]', kind: 'collection', label: 'Item' },
    { path: 'lines[].lots[]', warning: 'cycle' },
    { path: 'shipping', kind: 'record' },
    { path: 'shipping.zip', warning: 'missing' },
    { path: 'billing', kind: 'record' },
    { path: 'billing.zip', warning: 'missing' },
    { path: 'buyer', kind: 'reference', age: 60 },
  ]);
  expect(result.truncated).toBe(false);
  expect(store.changes().written).toEqual([]);
});

it('bounds expansion across reusable model branches', () => {
  const models = Array.from({ length: 10 }, (_, i) => ({
    id: 'm' + i, fields: ['left', 'right'].map(name => ({ name, valueObjectId: 'v' + i })),
  }));
  const valueObjects = models.map((_, i) => ({ id: 'v' + i, modelId: 'm' + (i + 1) }));
  const result = aggregateShape(ModelStore.from({ models, valueObjects }), 'm0');
  expect(result.truncated).toBe(true);
  expect(result.rows.length).toBeLessThanOrEqual(512);
});

it('separates missing targets and models, preserves code tables and limits depth', () => {
  const models = Array.from({ length: 20 }, (_, i) => ({
    id: 'm' + i, fields: [{ name: 'child', entityId: 'item' + i }],
  }));
  const entities = models.map((_, i) => ({ id: 'item' + i, modelId: 'm' + (i + 1) }));
  const store = ModelStore.from({ models, entities, codeTables: [{ id: 'codes', name: 'Kinds' }] });
  store.put('models', { id: 'root', fields: [
    { referenceAggregateId: 'codes' }, { entityId: 'lost' }, { entityId: 'item19' },
  ] });
  expect(aggregateShape(store, 'root').rows).toMatchObject([
    { path: '?', label: 'Kinds', bucket: 'codeTables' }, { warning: 'missing' }, { warning: 'model' },
  ]);
  expect(aggregateShape(store, 'm0').rows.at(-1)?.warning).toBe('depth');
});
