import type { CatalogEntry } from './catalog.js';

/** The same item backs a grouped catalog row and its flat search result. */
export interface CatalogRow {
  id: string;
  label: string;
  kind: string;
  owner?: string;
  code?: string;
  entry?: CatalogEntry;
  relation?: boolean;
}

const fold = (s: string) => String(s ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

/** Normalize once per projection and language. Buckets keep ties in catalog order. */
export function catalogSearch(rows: CatalogRow[]) {
  const index = rows.map(row => ({
    row,
    label: fold(row.label),
    id: fold(row.id),
    code: fold(row.code ?? ''),
    text: fold([row.label, row.id, row.code, row.kind, row.owner].join(' ')),
  }));
  return (input: string): CatalogRow[] => {
    const query = fold(input.trim());
    if (!query) return [];
    const words = query.split(/\s+/);
    const buckets: CatalogRow[][] = [[], [], [], []];
    for (const { row, id, label, code, text } of index) {
      if (!words.every(word => text.includes(word))) continue;
      const rank = id === query || code === query ? 0 : label === query ? 1 :
        label.startsWith(query) || code.startsWith(query) || id.startsWith(query) ? 2 : 3;
      buckets[rank].push(row);
    }
    return buckets.flat();
  };
}

export const SEARCH_PAGE = 40;

/** Keep keyboard focus on the input. The list always contains the active descendant. */
export function searchPage(rows: CatalogRow[], cursor: number) {
  const active = Math.max(-1, Math.min(cursor, rows.length - 1));
  const start = Math.floor(Math.max(0, active) / SEARCH_PAGE) * SEARCH_PAGE;
  return { active, start, rows: rows.slice(start, start + SEARCH_PAGE), total: rows.length };
}
