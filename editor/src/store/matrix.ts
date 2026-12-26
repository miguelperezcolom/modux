/** One type against another: what each element has to do with each of the others, and what has nothing. */
import { namedIn } from './named.js';
import type { ModelStore } from './store.js';

export interface MatrixItem { id: string; name: string }
/** Who says so: one of the two (`said`), a line drawn between them (`drawn`), a scenario that is still to be run (`scenario`). */
export type How = 'said' | 'drawn' | 'scenario';
export interface Matrix {
  rows: MatrixItem[]; columns: MatrixItem[];
  /** By row and then by column: the element that says it. Only what is related is there. */
  marks: Map<string, Map<string, string>>;
  /** The same pairs: every way each one is said. */
  how: Map<string, Map<string, Set<How>>>;
}

type Node = Record<string, unknown>;
const called = (x: Node) => String(x.name || x.label || x.title || x.id);

/**
 * What an element names, as the elements that hold it. What it does through an operation counts as its own:
 * a use case that calls the operation that emits an event has to do with that event.
 */
export function reaching(store: ModelStore): (element: Node & { id: string }) => Set<string> {
  // every id: the element it is or is in, and the operation when it is one
  const home = new Map<string, { root: string; operation?: Node }>();
  const place = (node: Node, root: string, field: string) => {
    if (typeof node.id === 'string' && !home.has(node.id)) home.set(node.id, { root, ...(field === 'operations' ? { operation: node } : {}) });
    for (const [name, value] of Object.entries(node)) for (const v of Array.isArray(value) ? value : [value]) if (v && typeof v === 'object') place(v as Node, root, name);
  };
  const types = store.types();
  // an element of its own wins over a piece with the same id
  for (const type of types) for (const e of store.all(type)) home.set(e.id, { root: e.id });
  for (const type of types) for (const e of store.all(type)) place(e, e.id, '');

  const named = namedIn(store);
  return (element) => {
    const found = new Set<string>(), seen = new Set<Node>();
    const look = (node: Node) => {
      if (seen.has(node)) return;
      seen.add(node);
      for (const [field, value] of Object.entries(node)) {
        if (field === 'id') continue;
        for (const v of Array.isArray(value) ? value : [value]) {
          if (v && typeof v === 'object') look(v as Node);
          else if (typeof v === 'string') for (const id of home.has(v) && /Ids?$/.test(field) ? [v] : named(field, v)) {
            const there = home.get(id)!;
            found.add(there.root);
            if (there.operation) look(there.operation);
          }
        }
      }
    };
    look(element);
    found.delete(element.id);
    return found;
  };
}

/** It does not matter which of the two says it. */
export function matrix(store: ModelStore, rowType: string, columnType: string): Matrix {
  const reached = reaching(store);
  const items = (type: string): MatrixItem[] => store.all(type).map((e) => ({ id: e.id, name: called(e) })).sort((a, b) => a.name.localeCompare(b.name));
  const rows = items(rowType), columns = items(columnType);
  const marks = new Map<string, Map<string, string>>(), how: Matrix['how'] = new Map();
  const mark = (row: string, column: string, by: string, way: How) => {
    if (!how.has(row)) how.set(row, new Map());
    how.get(row)!.set(column, (how.get(row)!.get(column) ?? new Set()).add(way));
    if (!marks.has(row)) marks.set(row, new Map());
    if (!marks.get(row)!.has(column)) marks.get(row)!.set(column, by);
  };
  const isColumn = new Set(columns.map((c) => c.id)), isRow = new Set(rows.map((r) => r.id));
  // a use case names a requirement only in the scenarios that prove it
  const way = (type: string, other: string): How => (type === 'useCases' && other === 'requirements' ? 'scenario' : 'said');
  for (const e of store.all(rowType)) for (const id of reached(e)) if (isColumn.has(id)) mark(e.id, id, e.id, way(rowType, columnType));
  for (const e of store.all(columnType)) for (const id of reached(e)) if (isRow.has(id)) mark(id, e.id, e.id, way(columnType, rowType));
  // the lines drawn by hand are elements of their own; what resolves a requirement is a realization, as everywhere else
  const requirements = new Set(store.all('requirements').map((r) => r.id));
  for (const line of store.all('archimateRelations')) {
    const from = String(line.sourceId ?? ''), to = String(line.targetId ?? '');
    if ((requirements.has(from) || requirements.has(to)) && !(requirements.has(to) && line.type === 'realization')) continue;
    if (isRow.has(from) && isColumn.has(to)) mark(from, to, from, 'drawn');
    if (isRow.has(to) && isColumn.has(from)) mark(to, from, from, 'drawn');
  }
  return { rows, columns, marks, how };
}
