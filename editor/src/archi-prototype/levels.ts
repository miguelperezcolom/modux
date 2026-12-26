/**
 * From the outside in: the levels of a system (project › system › service › context), which views
 * tell each one, and the view a level starts from. The views are the ones there have always been: the one of
 * a level is known by its id. Testable without a DOM.
 */
import type { ModuxModel } from '../model.js';
import type { ViewDocument } from '../host/ide-fs.js';
import type { PlacedBox } from './placement.js';
import { catalogEntries } from './catalog.js';
import { relatedTo } from './view-edges.js';

/** What can be entered. */
export const LEVELS: readonly string[] = ['system', 'deployment', 'component'];

const PREFIX = 'in-';
export const levelViewId = (id: string) => `${PREFIX}${id}`;

/** What a view is the inside of, if it is the one of a level. */
export function subjectOf(m: ModuxModel, viewId?: string): string | undefined {
  const id = viewId?.startsWith(PREFIX) ? viewId.slice(PREFIX.length) : undefined;
  return id && [...(m.systems ?? []), ...(m.services ?? []), ...m.boundedContexts].some((x) => x.id === id) ? id : undefined;
}

const contextsOf = (m: ModuxModel, serviceId: string): string[] => {
  const modules = new Set(m.services?.find((s) => s.id === serviceId)?.moduleIds ?? []);
  return [...new Set((m.modules ?? []).filter((x) => modules.has(x.id) && x.boundedContextId).map((x) => x.boundedContextId))];
};
const serviceOf = (m: ModuxModel, contextId: string) => m.services?.find((s) => contextsOf(m, s.id).includes(contextId))?.id;
/** A service says nothing about systems: it is in the one all its contexts are part of. */
const systemOf = (m: ModuxModel, serviceId: string): string | undefined => {
  const systems = new Set(contextsOf(m, serviceId).map((id) => m.boundedContexts.find((c) => c.id === id)?.parentSystemId));
  return systems.size === 1 ? [...systems][0] : undefined;
};

/** From the outermost to the element itself. */
export function pathOf(m: ModuxModel, id: string): string[] {
  const systems = m.systems ?? [], owner = new Map(catalogEntries(m).map((e) => [e.id, e.ownerId]));
  const up = (x: string): string | undefined => {
    if (systems.some((s) => s.id === x)) return systems.find((s) => s.id === x)!.parentSystemId;
    if (m.services?.some((s) => s.id === x)) return systemOf(m, x);
    const context = m.boundedContexts.find((c) => c.id === x);
    if (context) {
      const service = serviceOf(m, x);
      // a service with contexts of several systems is not between the context and its own
      return service && (!context.parentSystemId || systemOf(m, service) === context.parentSystemId) ? service : context.parentSystemId;
    }
    return owner.get(x);
  };
  const path: string[] = [];
  for (let x: string | undefined = id; x && !path.includes(x); x = up(x)) path.unshift(x);
  return path;
}

/** What is right inside: of a system, its services, and the contexts and systems no service of it holds. */
export function insideOf(m: ModuxModel, id: string): string[] {
  // its modules say how it is deployed, not what it is about
  if (m.boundedContexts.some((c) => c.id === id)) return catalogEntries(m).filter((e) => e.ownerId === id && e.kind !== 'module').map((e) => e.id);
  if (m.services?.some((s) => s.id === id)) return contextsOf(m, id);
  const parts = m.boundedContexts.filter((c) => c.parentSystemId === id).map((c) => c.id);
  const services = (m.services ?? []).filter((s) => systemOf(m, s.id) === id).map((s) => s.id);
  const held = new Set(services.flatMap((s) => contextsOf(m, s)));
  return [...services, ...parts.filter((c) => !held.has(c)), ...(m.systems ?? []).filter((s) => s.parentSystemId === id).map((s) => s.id)];
}

/** The view of a level, and the others that already draw what is inside: those are offered first. */
export function viewsOf(m: ModuxModel, id: string, views: readonly ViewDocument[], current?: string): { own?: ViewDocument; others: ViewDocument[] } {
  const inside = new Set(insideOf(m, id));
  return {
    own: views.find((v) => v.viewId === levelViewId(id)),
    others: views.filter((v) => v.viewId !== levelViewId(id) && v.viewId !== current && !v.viewId?.startsWith(PREFIX) && v.memberIds.some((x) => inside.has(x))),
  };
}

/** The views that are not the inside of anything: where a project is told as a whole. */
export const outerViews = (m: ModuxModel, views: readonly ViewDocument[]) => views.filter((v) => !subjectOf(m, v.viewId));

const GAP = 24, TITLE = 40, EDGE = 20;

/**
 * What a level starts with: its box, what it already has inside, and at its sides what it has to do with.
 * `drawn`: what is drawn inside and the model cannot say yet, such as a service without contexts.
 */
export function levelBoxes(m: ModuxModel, id: string, sizeOf: (id: string) => { w: number; h: number }, drawn: readonly string[] = []): PlacedBox[] {
  type Block = { id: string; w: number; h: number; kids: (Block & { dx: number; dy: number })[] };
  const block = (x: string, seen: string[]): Block => {
    const own = sizeOf(x), kids = (x === id ? [...new Set([...insideOf(m, x), ...drawn])] : m.services?.some((s) => s.id === x) ? insideOf(m, x) : []).filter((k) => !seen.includes(k)).map((k) => block(k, [...seen, x]));
    const columns = Math.min(4, Math.ceil(Math.sqrt(kids.length)));
    let dy = TITLE, w = own.w;
    const placed: Block['kids'] = [];
    for (let i = 0; i < kids.length; i += columns) {
      let dx = EDGE;
      const row = kids.slice(i, i + columns);
      for (const k of row) { placed.push({ ...k, dx, dy }); dx += k.w + GAP; }
      w = Math.max(w, dx - GAP + EDGE);
      dy += Math.max(...row.map((k) => k.h)) + GAP;
    }
    return { id: x, w, h: Math.max(own.h, kids.length ? dy - GAP + EDGE : own.h), kids: placed };
  };
  const out: PlacedBox[] = [];
  const put = (b: Block, left: number, top: number) => {
    out.push({ id: b.id, x: left + b.w / 2, y: top + b.h / 2, w: b.w, h: b.h });
    for (const k of b.kids) put(k, left + k.dx, top + k.dy);
  };
  const main = block(id, []);
  put(main, 0, 0);
  const { sources, targets } = relatedTo(m, id), taken = new Set([...out.map((b) => b.id), ...pathOf(m, id), ...insideOf(m, id)]);
  const column = (ids: string[], side: -1 | 1) => {
    let top = 0;
    for (const x of ids) {
      if (taken.has(x)) continue;
      taken.add(x);
      const { w, h } = sizeOf(x);
      out.push({ id: x, x: side < 0 ? -120 - w / 2 : main.w + 120 + w / 2, y: top + h / 2, w, h });
      top += h + GAP;
    }
  };
  column(sources, -1); column(targets, 1);
  return out;
}

/** The kinds that make sense next, by where one is; the palette has the rest as always. */
const NEXT: Record<string, string[]> = {
  '': ['system', 'person', 'external-system', 'am:Requirement'],
  system: ['deployment', 'component', 'person', 'external-system'],
  deployment: ['component', 'ui-app', 'api', 'content-store'],
  component: ['usecase', 'aggregate', 'event', 'query-service', 'policy', 'workflow'],
  usecase: ['use-case-step', 'model', 'person', 'am:Requirement'],
  policy: ['use-case-step', 'model', 'event'],
  aggregate: ['operation', 'invariant', 'entity', 'value-object', 'event'],
  'ui-app': ['page', 'person', 'usecase'],
};
/** `kinds`: what is selected, what the view is the inside of, and what the view has. The first that says something wins. */
export function nextPieces(selected: string | undefined, subject: string | undefined, drawn: readonly string[]): { at: string; kinds: string[] } {
  const deepest = [...LEVELS].reverse().find((k) => drawn.includes(k));
  const at = [selected, subject, deepest].find((k) => k && NEXT[k]) ?? '';
  return { at, kinds: NEXT[at] };
}
