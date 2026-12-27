import type { Scene } from '../scene.js';
import { everything, valueAt } from '../store/schema.js';
import type { ModelStore } from '../store/store.js';

type Box = { id: string; label: string; kind: string; x: number; y: number; w: number; h: number; fingerprint: string };
type Link = { id: string; kind: string; label: string; sourceId: string; targetId: string };
export interface DiagramBaseline { format: 1; view: string; nodes: Box[]; edges: Link[] }

async function digest(text: string) {
  const bytes = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  return [...new Uint8Array(bytes)].map(n => n.toString(16).padStart(2, '0')).join('');
}

export async function folder(view: string) {
  return 'changes/diagrams/' + await digest(view);
}

export async function capture(view: string, scene: Scene, store: ModelStore): Promise<DiagramBaseline> {
  const fields = new Map<string, unknown>();
  const ids = new Set(scene.nodes.map(n => n.id));
  for (const e of everything(store)) {
    if (ids.has(e.id) && (!fields.has(e.id) || !e.path.length))
      fields.set(e.id, valueAt(store.get(e.type, e.rootId), e.path));
  }
  const nodes = await Promise.all(scene.nodes.map(async ({ id, label, kind, x, y, w, h }) => {
    const content = JSON.stringify(fields.get(id) ?? null, (_, v) =>
      v && typeof v === 'object' && !Array.isArray(v)
        ? Object.fromEntries(Object.keys(v).sort().map(k => [k, v[k]])) : v);
    return { id, label, kind, x, y, w, h, fingerprint: await digest(content) };
  }));
  const edges = scene.edges.filter(e => ids.has(e.sourceId) && ids.has(e.targetId))
    .map(({ id, kind, sourceId, targetId, label }) => ({ id, kind, sourceId, targetId, label: label ?? '' }));
  return { format: 1, view, nodes, edges };
}

export function readSnapshot(text: string, view: string): DiagramBaseline {
  const data = JSON.parse(text);
  const invalid = () => { throw new Error('Invalid diagram snapshot'); };
  if (data?.format !== 1 || data.view !== view || !Array.isArray(data.nodes) || !Array.isArray(data.edges)) invalid();
  const ids = new Set<string>();
  const nodes = data.nodes.map(({ id, kind, label, x, y, w, h, fingerprint }: Box) => {
    if (![id, kind, label, fingerprint].every(v => typeof v === 'string') || !id || ids.has(id)
        || ![x, y, w, h].every(Number.isFinite) || w <= 0 || h <= 0) invalid();
    ids.add(id);
    return { id, kind, label, x, y, w, h, fingerprint };
  });
  const edges = data.edges.map(({ id, kind, label, sourceId, targetId }: Link) => {
    if (![id, kind, label].every(v => typeof v === 'string') || !ids.has(sourceId) || !ids.has(targetId)) invalid();
    return { id, kind, label, sourceId, targetId };
  });
  return { format: 1, view, nodes, edges };
}

export type Status = 'added' | 'modified' | 'removed';
export const colors = { added: '#bbf7d0', modified: '#fde68a', removed: '#fecaca' };
export function compare(before: DiagramBaseline, after: DiagramBaseline) {
  if (before.view !== after.view) throw new Error('Different views');
  const changes: { status: Status; label: string }[] = [];
  const previous = new Map(before.nodes.map(n => [n.id, n]));
  const current = new Map(after.nodes.map(n => [n.id, n]));
  // When a replacement occupies the old position, keep the removed box visible below the drawing.
  let bottom = after.nodes.reduce((y, n) => Math.max(y, n.y + n.h / 2), 0);
  const nodes = [...after.nodes, ...before.nodes.filter(n => !current.has(n.id))].map(n => {
    const old = previous.get(n.id);
    const status = !old ? 'added' : !current.has(n.id) ? 'removed'
      : n.kind !== old.kind || n.label !== old.label || n.fingerprint !== old.fingerprint ? 'modified' : null;
    if (status) changes.push({ status, label: old && n.label !== old.label ? old.label + ' → ' + n.label : n.label });
    if (status === 'removed' && after.nodes.some(a =>
        Math.abs(a.x - n.x) < (a.w + n.w) / 2 && Math.abs(a.y - n.y) < (a.h + n.h) / 2)) {
      bottom += n.h + 40;
      return { ...n, y: bottom - n.h / 2, fill: colors.removed, status };
    }
    return { ...n, fill: status ? colors[status] : '#f1f5f9', status };
  });
  const key = (e: Link) => JSON.stringify([e.sourceId, e.targetId, e.kind, e.label]);
  const oldKeys = new Set(before.edges.map(key)), newKeys = new Set(after.edges.map(key));
  const edges = [...after.edges, ...before.edges.filter(e => !newKeys.has(key(e)))].map(e => {
    const status = !oldKeys.has(key(e)) ? 'added' : !newKeys.has(key(e)) ? 'removed' : null;
    const boxes = status === 'removed' ? previous : current;
    if (status) changes.push({ status, label: boxes.get(e.sourceId)?.label + ' → ' + boxes.get(e.targetId)?.label + ' · ' + (e.label || e.kind) });
    return { ...e, status };
  });
  return { nodes, edges, changes };
}
