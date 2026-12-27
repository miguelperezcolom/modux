/**
 * What a free-form view draws from the model beyond its boxes: the lines between the elements it
 * shows, what each element is related to, and the detail an open box lists. All of it is derived,
 * nothing is stored in the view. Kept apart from the shell so it is testable without a DOM.
 */
import { flatContent } from './page-content.js';
import type { ModuxModel, UseCaseRef } from '../model.js';
import type { SceneEdge } from '../scene.js';
import { t } from '../i18n/index.js';
import { allOperations, catalogEntries } from './catalog.js';
import { REL_NOTATION } from './magic.js';
import { containerOf, flatMenu, modelLines } from './view-lines.js';

export interface Box { x: number; y: number; w: number; h: number }

const allUseCases = (m: ModuxModel): UseCaseRef[] =>
  [...m.boundedContexts.flatMap((bc) => bc.useCases ?? []), ...(m.looseUseCases ?? [])];

/**
 * The lines among the shown elements. A null box means "shown, position unknown": nothing counts
 * as nested then, so every relation gets its line.
 */
export function viewEdges(m: ModuxModel, shown: ReadonlyMap<string, Box | null>): SceneEdge[] {
  const edges: SceneEdge[] = [];
  const both = (a?: string | null, b?: string | null): boolean => !!a && !!b && shown.has(a) && shown.has(b);
  // A child drawn inside its owner needs no composition line: the nesting already says it (as in
  // ArchiMate). The line only shows when the two are apart on the canvas.
  const nestedIn = (childId: string, ownerId: string) => {
    const c = shown.get(childId), o = shown.get(ownerId);
    return !!c && !!o && Math.abs(c.x - o.x) < o.w / 2 && Math.abs(c.y - o.y) < o.h / 2;
  };
  for (const r of m.relations ?? []) if (both(r.sourceId, r.targetId))
    edges.push({ id: `rel:${r.sourceId}->${r.targetId}`, sourceId: r.sourceId, targetId: r.targetId, kind: 'association', markerEnd: 'open-arrow', label: r.type ?? undefined });
  for (const a of m.aggregates ?? []) if (a.boundedContextId && both(a.id, a.boundedContextId) && !nestedIn(a.id, a.boundedContextId))
    edges.push({ id: `agg-ctx:${a.id}`, sourceId: a.boundedContextId, targetId: a.id, kind: 'composition', markerStart: 'diamond' });
  for (const e of m.entities ?? []) if (e.aggregateId && both(e.id, e.aggregateId))
    edges.push({ id: `ent-agg:${e.id}`, sourceId: e.aggregateId, targetId: e.id, kind: 'composition', markerStart: 'diamond' });
  for (const v of m.valueObjects ?? []) if (v.aggregateId && both(v.id, v.aggregateId))
    edges.push({ id: `vo-agg:${v.id}`, sourceId: v.aggregateId, targetId: v.id, kind: 'composition', markerStart: 'diamond' });
  // What else a context nests (use cases, events, read models, query services…): composed by it too.
  for (const e of catalogEntries(m)) if (e.ownerId && e.kind !== 'aggregate' && both(e.id, e.ownerId) && !nestedIn(e.id, e.ownerId))
    edges.push({ id: `nest-ctx:${e.id}`, sourceId: e.ownerId, targetId: e.id, kind: 'composition', markerStart: 'diamond' });
  // Hand-drawn ArchiMate relations, in their notation.
  const told = (m.archimateRelations ?? []).filter((r) => both(r.sourceId, r.targetId));
  // who uses a part uses the whole: with both on the canvas, one inside the other, the part says it
  const saidInside = (r: (typeof told)[number]) => r.type === 'association' && !!r.label && told.some((o) => o !== r && o.type === r.type && o.label === r.label
    && o.sourceId === r.sourceId && o.targetId !== r.targetId && nestedIn(o.targetId, r.targetId) && shown.get(o.targetId)!.w < shown.get(r.targetId)!.w);
  for (const r of told) if (!saidInside(r))
    edges.push({ id: `ar:${r.id}`, sourceId: r.sourceId, targetId: r.targetId, kind: r.type, label: r.label, ...(REL_NOTATION[r.type] ?? {}),
      // one that says something is read one way: «uses»
      ...(r.type === 'association' && r.label ? { markerEnd: 'open-arrow' } : {}) } as SceneEdge);
  // A named realization already carries this fact. Keep its original id, style and bends.
  for (const requirement of m.requirements ?? []) {
    const targetId = requirement.id;
    if (!shown.has(targetId)) continue;
    for (const sourceId of new Set(requirement.resolvedByIds)) {
      if (!both(sourceId, targetId) || sourceId === targetId ||
          told.some(r => r.type === 'realization' && r.sourceId === sourceId && r.targetId === targetId)) continue;
      edges.push({ id: `resolves:${sourceId}->${targetId}`, sourceId, targetId,
        kind: 'realization', ...REL_NOTATION.realization });
    }
  }
  // A UI app serves the actors that open it.
  for (const u of m.actorAppUses ?? []) if (both(u.appId, u.actorId))
    edges.push({ id: `actor-app:${u.actorId}->${u.appId}`, sourceId: u.appId, targetId: u.actorId, kind: 'serving', markerEnd: 'open-arrow' });
  // A projection writes its read model.
  for (const p of m.projections ?? []) if (p.readModelId && both(p.id, p.readModelId))
    edges.push({ id: `proj-rm:${p.id}`, sourceId: p.id, targetId: p.readModelId, kind: 'access', markerEnd: 'open-arrow', dashed: true, dashArray: '2 3' });

  // The UI fires use cases: from the menu of an app, or from a button of a page. One line per pair,
  // named after every entry that fires it.
  const fires = new Map<string, { sourceId: string; targetId: string; labels: string[] }>();
  const fire = (sourceId: string, targetId: string | undefined, label: string) => {
    if (!targetId || !both(sourceId, targetId)) return;
    const id = `ui-uc:${sourceId}->${targetId}`;
    const line = fires.get(id) ?? { sourceId, targetId, labels: [] };
    if (label && !line.labels.includes(label)) line.labels.push(label);
    fires.set(id, line);
  };
  for (const app of m.uiApps ?? []) for (const { item } of flatMenu(app.menuItems)) fire(app.id, item.useCaseId, item.label);
  for (const page of m.pages ?? []) for (const b of page.buttons ?? []) fire(page.id, b.useCaseId, b.label);
  for (const page of m.pages ?? []) for (const n of flatContent(page.content)) fire(page.id, n.useCaseId, n.label ?? n.title ?? '');
  for (const [id, { sourceId, targetId, labels }] of fires)
    edges.push({ id, sourceId, targetId, kind: 'triggering', ...REL_NOTATION.triggering, label: labels.join(', ') || undefined });

  // A use case reads its input model and writes its output one. The access line always starts at the
  // use case, as ArchiMate wants; the arrow says which way the data goes.
  for (const uc of allUseCases(m)) {
    const access = (modelId: string, way: 'in' | 'out' | 'inout'): SceneEdge => ({
      id: `uc-model:${uc.id}->${modelId}:${way}`, sourceId: uc.id, targetId: modelId, kind: 'access', dashed: true, dashArray: '2 3',
      ...(way !== 'out' ? { markerStart: 'open-arrow' as const } : {}),
      ...(way !== 'in' ? { markerEnd: 'open-arrow' as const } : {}),
      label: t(way === 'in' ? 'archi.edge.input' : way === 'out' ? 'archi.edge.output' : 'archi.edge.inputOutput'),
    });
    const { inputModelId: input, outputModelId: output } = uc;
    if (input && input === output) { if (both(uc.id, input)) edges.push(access(input, 'inout')); continue; }
    if (input && both(uc.id, input)) edges.push(access(input, 'in'));
    if (output && both(uc.id, output)) edges.push(access(output, 'out'));
  }

  // A file field holds contents of a type: its model does, or the aggregate that model belongs to when
  // the model itself is not on the view. And a type of content is kept in a store.
  for (const model of m.models ?? []) {
    const byType = new Map<string, string[]>();
    for (const f of model.fields ?? []) if (f.contentTypeId) byType.set(f.contentTypeId, [...(byType.get(f.contentTypeId) ?? []), f.name]);
    if (!byType.size) continue;
    const holders = shown.has(model.id) ? [model.id] : (m.aggregates ?? []).filter((a) => a.modelId === model.id).map((a) => a.id);
    for (const [typeId, names] of byType) for (const holder of holders) if (both(holder, typeId))
      edges.push({ id: `content:${holder}->${typeId}`, sourceId: holder, targetId: typeId, kind: 'association', markerEnd: 'open-arrow', label: names.join(', ') });
  }
  for (const c of m.contentTypes ?? []) if (both(c.id, c.contentStoreId))
    edges.push({ id: `content-store:${c.id}`, sourceId: c.id, targetId: c.contentStoreId!, kind: 'association', markerEnd: 'open-arrow', label: t('archi.edge.keptIn') });

  // A mapping turns one model into another. It is a line, not a box: that is all it is.
  for (const mm of m.modelMappings ?? []) if (mm.sourceModelId !== mm.targetModelId && both(mm.sourceModelId, mm.targetModelId))
    edges.push({ id: `mapping:${mm.id}`, sourceId: mm.sourceModelId!, targetId: mm.targetModelId!, kind: 'association', markerEnd: 'open-arrow', label: mm.name || mm.id });

  // Every other relation the model holds. What lives inside something (a table of an external system,
  // an operation of an API) is drawn at its container when it has no box of its own.
  const up = containerOf(m);
  const at = (id: string) => (shown.has(id) ? id : up.get(id) ?? id);
  const drawn = new Map<string, SceneEdge>();
  // what a step on the view says, its use case does not say again; without the step, the use case does
  const byStep = new Set<string>();
  for (const u of allUseCases(m)) for (const s of u.steps ?? []) if (shown.has(s.id))
    for (const id of [s.useCaseId, s.aggregateId, s.queryServiceId, s.domainEventId, s.applicationEventId]) if (id) { byStep.add(`${u.id}->${id}`); byStep.add(`${id}->${u.id}`); }
  for (const l of modelLines(m)) {
    const sourceId = at(l.sourceId), targetId = at(l.targetId);
    const prefix = l.id.slice(0, l.id.indexOf(':'));
    if (prefix === 'step-does' && !(shown.has(l.sourceId) && up.get(l.sourceId)) && !(shown.has(l.targetId) && up.get(l.targetId))) continue;
    // what is said field by field is only said between fields: their models have their own line
    if (['maps-field', 'search-in'].includes(prefix) && !both(l.sourceId, l.targetId)) continue;
    if (['uc-call', 'agg-call', 'qs-call', 'emits'].includes(prefix) && byStep.has(`${l.sourceId}->${l.targetId}`)) continue;
    if (sourceId === targetId || !both(sourceId, targetId)) continue;
    if (l.kind === 'composition' && nestedIn(targetId, sourceId)) continue;
    const id = `${l.id.slice(0, l.id.indexOf(':'))}:${sourceId}->${targetId}`;
    const old = drawn.get(id);
    if (old) { if (l.label && !(old.label ?? '').split(', ').includes(l.label)) old.label = old.label ? `${old.label}, ${l.label}` : l.label; continue; }
    const notation = l.kind === 'note' ? { dashed: true, dashArray: '3 3' } : l.kind === 'association' ? { markerEnd: 'open-arrow' as const } : REL_NOTATION[l.kind] ?? {};
    drawn.set(id, {
      id, sourceId, targetId, kind: l.kind, label: l.label, ...notation,
      ...(l.reads ? { markerStart: 'open-arrow' as const, markerEnd: undefined } : {}),
    } as SceneEdge);
  }
  edges.push(...drawn.values());
  return edges;
}

/** What an element is directly related to, by the side of the line it is on. */
export function relatedTo(m: ModuxModel, id: string): { sources: string[]; targets: string[] } {
  const all = new Map(catalogEntries(m).map((e) => [e.id, null]));
  const sources = new Set<string>(), targets = new Set<string>();
  // what it is made of is not something else it is related to
  const pieces = new Set(catalogEntries(m).filter((e) => ['model-field', 'use-case-step', 'operation-step', 'gateway-operation'].includes(e.kind) && e.ownerId === id).map((e) => e.id));
  for (const e of viewEdges(m, all)) {
    // the type of one of its fields is
    if (e.id.startsWith('field:') && pieces.has(e.sourceId)) { targets.add(e.targetId); continue; }
    if (e.sourceId === e.targetId || pieces.has(e.targetId) || pieces.has(e.sourceId)) continue;
    if (e.targetId === id) sources.add(e.sourceId);
    else if (e.sourceId === id) targets.add(e.targetId);
  }
  for (const s of sources) targets.delete(s); // related both ways: it goes on one side only
  return { sources: [...sources], targets: [...targets] };
}

/** A model's fields as `name: type`, a reference by the name of what it refers to; `*` = mandatory. */
function fieldRows(m: ModuxModel, modelId?: string): string[] {
  const names = new Map(catalogEntries(m).map((e) => [e.id, e.label]));
  return (m.models?.find((x) => x.id === modelId)?.fields ?? []).map((f) => {
    const type = f.ref ? names.get(f.ref.id) ?? f.ref.id : f.type;
    return `${f.name}${f.required ? '*' : ''}${type ? `: ${type}${f.collection ? '[]' : ''}` : ''}`;
  });
}

/**
 * What an open box lists, by what the element is: the fields of a model, the menu of an app, the
 * steps of a use case, the records of a domain, the operations of an API…
 */
export function detailRows(m: ModuxModel, id: string): string[] {
  const find = <T extends { id: string }>(list?: T[]) => list?.find((x) => x.id === id);
  if (find(m.models)) return fieldRows(m, id);
  const agg = find(m.aggregates);
  if (agg) return [...fieldRows(m, agg.modelId), ...(agg.operations ?? []).map((o) => `${o.name}()`)];
  const ent = find(m.entities);
  if (ent) return fieldRows(m, ent.modelId);
  const op = allOperations(m).find((x) => x.op.id === id)?.op;
  if (op) return (op.steps ?? []).map((s, i) => `${i + 1}. ${s.name || s.type || s.id}`);
  const rule = [...(m.aggregates ?? []), ...(m.entities ?? []), ...(m.valueObjects ?? [])].flatMap((x) => x.invariants ?? []).find((x) => x.id === id);
  if (rule) return rule.expression ? [rule.expression] : [];
  const list = find(m.enums);
  if (list) return (list.values ?? []).map((v) => v.name);
  const flag = find(m.featureSwitches);
  if (flag) return [`${flag.type ?? 'bool'}${flag.defaultValue === undefined ? '' : ` = ${flag.defaultValue}`}`];
  const table = find(m.codeTables);
  if (table) return (table.fields ?? []).map((f) => (f.type ? `${f.name}: ${f.type}` : f.name));
  const page = find(m.pages);
  if (page) return [...(page.route ? [page.route] : []), ...(page.viewmodelFields ?? []).map((f) => f.label ?? f.name), ...(page.buttons ?? []).map((b) => `[${b.label}]`)];
  const group = find(m.buttonGroups);
  if (group) return (group.buttons ?? []).map((b) => `[${b.label ?? b.id}]`);
  const ui = find(m.uis);
  if (ui) return [ui.path || '/'];
  const shell = find(m.uiShells);
  if (shell) return [shell.title, shell.url, shell.designSystem].filter((x): x is string => !!x);
  const url = find(m.urls);
  if (url) return url.url ? [url.url] : [];
  const domain = find(m.domains);
  if (domain) return (domain.records ?? []).map((r) => `${r.name || '@'} ${r.type ?? ''} ${r.value ?? ''}`.trim());
  const api = find(m.apis);
  if (api) return (api.operations ?? []).map((o) => [o.httpMethod, o.path ?? o.name].filter(Boolean).join(' '));
  const wf = find(m.workflows) ?? find(m.processes);
  if (wf) return (wf.steps ?? []).map((s, i) => `${i + 1}. ${s.name || s.id}`);
  const ext = find(m.externalSystems);
  if (ext) return [...(ext.useCases ?? []), ...(ext.tables ?? []), ...(ext.mcpServers ?? [])].map((x) => x.name);
  const qs = m.boundedContexts.flatMap((bc) => bc.queryServices ?? []).find((x) => x.id === id);
  if (qs) return (qs.operations ?? []).map((o) => `${o.name}()`);
  const app = m.uiApps?.find((x) => x.id === id);
  if (app) return flatMenu(app.menuItems).map(({ item, depth }) => `${'\u00a0\u00a0'.repeat(depth)}${item.label}`);
  const uc = allUseCases(m).find((x) => x.id === id);
  return (uc?.steps ?? []).map((s, i) => `${i + 1}. ${s.name || s.type || s.id}`);
}

const ROW_H = 15, HEAD_H = 34;
/** How many rows fit in an open box of this height, below its name. */
export const rowsThatFit = (h: number): number => Math.max(0, Math.floor((h - HEAD_H) / ROW_H));

/** The box grown to show its rows; its top-left corner stays where it was. */
export function openBox(b: Box, rows: string[]): Box {
  const longest = Math.max(0, ...rows.map((r) => r.length));
  const w = Math.max(b.w, Math.min(320, Math.ceil(longest * 6.5) + 20));
  const h = Math.max(b.h, HEAD_H + rows.length * ROW_H + 6);
  return resizeFromCorner(b, w, h);
}

/** The box at another size, its top-left corner where it was (x/y are the centre). */
export const resizeFromCorner = (b: Box, w: number, h: number): Box =>
  ({ x: b.x + (w - b.w) / 2, y: b.y + (h - b.h) / 2, w, h });

/** The nearest height, straight up or down from where the box is, at which it overlaps no other. */
export function freeInColumn(b: Box, others: readonly Box[], gap = 24): number {
  const clear = (y: number) => others.every((o) =>
    Math.abs(b.x - o.x) >= (b.w + o.w) / 2 + gap || Math.abs(y - o.y) >= (b.h + o.h) / 2 + gap);
  // The answer is the wanted height or one that just touches some other box.
  const touching = others.flatMap((o) => [-1, 1].map((side) => o.y + side * ((b.h + o.h) / 2 + gap)));
  return [b.y, ...touching].filter(clear).sort((p, q) => Math.abs(p - b.y) - Math.abs(q - b.y))[0] ?? b.y;
}
