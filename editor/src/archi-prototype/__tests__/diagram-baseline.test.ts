import { expect, it } from 'vitest';
import { capture, compare, readSnapshot } from '../diagram-baseline.js';
import { ModelStore } from '../../store/store.js';

const node = { id: 'svc', label: 'Shop', kind: 'deployment', x: 150, y: 120, w: 100, h: 60 };
const scene = { nodes: [node], edges: [] };

it('ignores layout and key order, preserves list order, and keeps field values out of the report', async () => {
  const snapshot = (record: { id: string; description: string; moduleIds: string[] }) => capture('orders', scene, ModelStore.from({ services: [record] }));
  const record = { id: 'svc', description: 'private draft', moduleIds: ['a','b'] };
  const saved = await snapshot(record);
  const text = JSON.stringify(saved);
  expect(text).not.toContain('private draft');
  const reordered = await snapshot({ moduleIds: record.moduleIds, description: record.description, id: 'svc' });
  reordered.nodes[0].x += 50;
  expect(compare(readSnapshot(text, 'orders'), reordered).changes).toEqual([]);
  const changed = await snapshot({ ...record, moduleIds: ['b','a'] });
  expect(compare(saved, changed).changes).toEqual([{ status: 'modified', label: 'Shop' }]);
  expect(() => readSnapshot(text, 'other')).toThrow();
  expect(() => readSnapshot(text.replace('"w":100','"w":-1'), 'orders')).toThrow();
});

it('keeps replaced boxes visible without rewriting either input', async () => {
  const before = await capture('one', scene, new ModelStore());
  const after = await capture('one', { nodes: [{ ...node, id: 'replacement' }], edges: [] }, new ModelStore());
  const { nodes } = compare(before, after);
  expect(nodes.map(n => n.status)).toEqual(['added','removed']);
  expect(nodes[1].y).toBeGreaterThan(nodes[0].y + node.h);
  expect(before.nodes[0].y).toBe(node.y);
});
