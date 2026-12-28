import { expect, it } from 'vitest';
import { catalogSearch, searchPage, SEARCH_PAGE } from '../catalog-search.js';

it('ranks identifiers and requirement codes before names and indexes owner and type together', () => {
  const find = catalogSearch([
    { id: 'old', label: 'RF-01', kind: 'Note' },
    { id: 'reading', label: 'RF-01 manual', kind: 'Document' },
    { id: 'cancel', label: 'Anulación', kind: 'Requirement', owner: 'Recepción', code: 'RF-01' },
    { id: 'RF-010', label: 'Anulación', kind: 'Use case', owner: 'Ventas' },
  ]);
  expect(find('rf-01').map(r => r.id)).toEqual(['cancel', 'old', 'reading', 'RF-010']);
  expect(find('  RECEpcion   anula  req  ').map(r => r.id)).toEqual(['cancel']);
  expect(find('RF-010')[0].owner).toBe('Ventas');
  expect(find('[a-z]')).toEqual([]);
});

it('bounds the rendered rows, including after the catalog shrinks', () => {
  const find = catalogSearch(Array.from({ length: 10_000 }, (_, i) =>
    ({ id: 'item-' + i, label: 'Sale', kind: 'Model' })));
  const all = find('sale');
  expect(searchPage(all, -1)).toMatchObject({ active: -1, total: 10_000, start: 0 });
  expect(searchPage(all, 255).rows).toHaveLength(SEARCH_PAGE);
  const last = searchPage(all, 10000);
  expect(last.rows[last.active - last.start].id).toBe('item-9999');
  expect(searchPage(find('item-9999'), last.active)).toMatchObject({ active: 0, total: 1, start: 0 });
  expect(searchPage([], 10)).toMatchObject({ active: -1, rows: [] });
});
