import type { ModuxModel, ScenarioRef } from '../model.js';
import { catalogEntries, type CatalogEntry } from './catalog.js';
import { viewEdges } from './view-edges.js';
import { modelLines } from './view-lines.js';

type Reason = 'consumer' | 'downstream' | 'owner' | 'related';
interface Hop { to: string; reason: Reason; uncertain: boolean }
export interface Impact {
  element: CatalogEntry;
  previous?: Impact;
  via?: Hop;
  distance: number;
  possible: boolean;
}
interface Check { useCase: CatalogEntry; scenario: ScenarioRef; via: Impact }

export function pathTo(target: Impact): Impact[] {
  const path: Impact[] = [];
  for (let at: Impact | undefined = target; at; at = at.previous) path.push(at);
  return path.reverse();
}

/** Follow the effect of a change, which can run against the arrow shown on the canvas.
 * Only modelled relationships count. Free text and matching names in test data do not. */
export function impactOf(m: ModuxModel, id: string) {
  const catalog = new Map(catalogEntries(m).map(e => [e.id, e]));
  const start = catalog.get(id);
  if (!start) return undefined;
  const graph = new Map<string, Hop[]>();
  function add(from: string, to: string, reason: Reason, uncertain = false) {
    if (from === to || !catalog.has(from) || !catalog.has(to)) return;
    if (!graph.has(from)) graph.set(from, []);
    graph.get(from)!.push({ to, reason, uncertain });
  }
  const shown = new Map([...catalog.keys()].map(key => [key, null]));
  for (const edge of viewEdges(m, shown)) {
    const { sourceId: a, targetId: b, kind } = edge;
    const prefix = edge.id.split(':', 1)[0];
    if (kind === 'note') continue;
    // A sketch alone cannot establish a runtime dependency.
    if (prefix === 'ar' || prefix === 'rel') {
      add(a, b, 'related', true);
      add(b, a, 'related', true);
    } else if (prefix === 'proj-rm') {
      add(a, b, 'downstream');
      add(b, a, 'consumer');
    } else if (kind === 'composition' || kind === 'aggregation') {
      // Changing a step changes the enclosing behavior. Membership of a context,
      // in contrast, is reason to review that context only. Never fan out to siblings.
      const piece = ['model-field', 'use-case-step', 'operation-step', 'workflow-step',
        'operation', 'query-operation', 'api-operation', 'gateway-operation', 'invariant'].includes(catalog.get(b)?.kind ?? '');
      add(b, a, 'owner', !piece);
    } else if (kind === 'access' || ['uc-call', 'ui-uc', 'state', 'field', 'shaped-by', 'opens', 'agg-ref', 'table-model', 'outbox'].includes(prefix)
      || (prefix === 'step-does' && ['usecase', 'policy'].includes(catalog.get(b)?.kind ?? ''))) {
      add(b, a, 'consumer');
    } else if (['triggering', 'flow', 'realization', 'serving'].includes(kind)) {
      add(a, b, 'downstream');
    } else {
      add(a, b, 'related', true);
      add(b, a, 'related', true);
    }
  }
  // With every step shown the renderer hides the equivalent use-case level edges.
  for (const line of modelLines(m)) {
    if (line.id.startsWith('emits:')) add(line.sourceId, line.targetId, 'downstream');
    if (line.id.startsWith('uc-call:') || line.id.startsWith('agg-call:')) add(line.targetId, line.sourceId, 'consumer');
    if (line.id.startsWith('qs-call:')) add(line.sourceId, line.targetId, 'downstream');
  }
  for (const r of m.requirements ?? []) for (const ref of r.resolvedByIds) add(ref, r.id, 'related', true);

  // Two breadth-first passes prefer a directed path over any speculative shortcut.
  // One predecessor per element bounds memory even when dependencies are cyclic.
  const root: Impact = { element: start, distance: 0, possible: false };
  const reached = new Map<string, Impact>([[id, root]]);
  const queue = [root];
  for (const allowPossible of [false, true]) {
    for (const previous of queue) for (const via of graph.get(previous.element.id) ?? []) {
      if (reached.has(via.to) || (via.uncertain && !allowPossible)) continue;
      const next = { element: catalog.get(via.to)!, previous, via,
        distance: previous.distance + 1, possible: previous.possible || via.uncertain };
      reached.set(via.to, next);
      queue.push(next);
    }
  }
  const checks: Check[] = [];
  for (const uc of [...m.boundedContexts.flatMap(c => c.useCases ?? []), ...(m.looseUseCases ?? [])]) {
    const useCase = catalog.get(uc.id);
    if (!useCase) continue;
    for (const scenario of uc.scenarios ?? []) {
      const facts = [...(scenario.given ?? []), ...(scenario.then ?? [])];
      const refs = [uc.id, ...(scenario.requirementIds ?? []), ...facts.flatMap(f => [f.eventId, f.aggregateId, f.invariantId])];
      const via = refs.flatMap(ref => ref && reached.has(ref) ? [reached.get(ref)!] : [])
        .sort((a, b) => Number(a.possible) - Number(b.possible) || a.distance - b.distance)[0];
      if (via) checks.push({ useCase, scenario, via });
    }
  }
  return { affected: queue.slice(1), checks };
}
