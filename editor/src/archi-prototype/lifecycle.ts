import type { ViewDocument } from '../host/ide-fs.js';
import type { ModuxModel, RequirementRef } from '../model.js';
import { catalogEntries } from './catalog.js';
import { allUseCases } from './page-content.js';

export const requirementTitle = (r: RequirementRef) => r.code ? `${r.code} · ${r.name}` : r.name;

type Scenario = { useCaseId: string; name: string };
type ResolverIndex = { drawn: Map<string, Set<string>>; scenarios: Map<string, Scenario[]> };
const indices = new WeakMap<ModuxModel, ResolverIndex>();

/** One pass per immutable projection, even for an analysis with thousands of requirements. */
function index(m: ModuxModel): ResolverIndex {
  const prior = indices.get(m);
  if (prior) return prior;
  const drawn = new Map<string, Set<string>>();
  const scenarios = new Map<string, Scenario[]>();
  for (const x of m.archimateRelations ?? []) if (x.type.toLowerCase() === 'realization') {
    const ids = drawn.get(x.targetId) ?? new Set<string>();
    ids.add(x.sourceId);
    drawn.set(x.targetId, ids);
  }
  for (const u of allUseCases(m)) for (const s of u.scenarios ?? []) {
    for (const id of new Set(s.requirementIds)) {
      const entries = scenarios.get(id) ?? [];
      entries.push({ useCaseId: u.id, name: `${u.name}: ${s.name || s.id}` });
      scenarios.set(id, entries);
    }
  }
  const result = { drawn, scenarios };
  indices.set(m, result);
  return result;
}

export const proofsOf = (m: ModuxModel, r: RequirementRef) => index(m).scenarios.get(r.id) ?? [];

/** Only count a resolver once. Keep every individual scenario available for inspection. */
export function resolversOf(m: ModuxModel, r: RequirementRef) {
  const seen = new Set(r.resolvedByIds);
  const said = [...seen];
  const drawn = [...(index(m).drawn.get(r.id) ?? [])].filter(id => !seen.has(id));
  for (const id of drawn) seen.add(id);
  const proving = [...new Set(proofsOf(m, r).map(p => p.useCaseId))].filter(id => !seen.has(id));
  return { said, drawn, proving };
}

export type Scope = 'requirement' | 'analysis' | 'design';
export const milestones = ['revision', 'governance', 'acceptance', 'maintenance', 'retirement'] as const;
export type Gap = 'criterion' | 'resolver' | 'evidence' | 'unknown' | 'outside';

/** Follow references only. The presence of an evidence field or a scenario says nothing about a test result. */
export function lifecycle(m: ModuxModel, scope: Scope, id: string, views?: ViewDocument[] | null) {
  const design = scope === 'design' ? m.hlas?.find(h => h.id === id) : undefined;
  const analyses = new Map(m.functionalAnalyses?.map(a => [a.id, a]));
  const analysisIds = new Set(scope === 'requirement'
    ? [...analyses.values()].filter(a => a.requirementIds.includes(id)).map(a => a.id)
    : scope === 'analysis' ? [id] : design?.analysisIds);
  const designs = design ? [design] : (m.hlas ?? []).filter(h => h.analysisIds.some(a => analysisIds.has(a)));
  const requirements = new Map(m.requirements?.map(r => [r.id, r]));
  const source = [...analysisIds].map(key => ({ id: key, analysis: analyses.get(key) }));
  const origins = new Map<string, Set<string>>();
  for (const a of source) for (const key of a.analysis?.requirementIds ?? []) {
    const from = origins.get(key) ?? new Set<string>();
    from.add(a.id);
    origins.set(key, from);
  }
  const ids = scope === 'requirement' ? [id] : [...origins.keys()];
  const names = new Map(catalogEntries(m).map(x => [x.id, x.label]));
  const decisions = new Map(m.decisions?.map(d => [d.id, d.name]));
  const files = new Map(views?.map(v => [v.file, v]));
  const listedViews = design?.views.map(v => ({ file: v.view, view: files.get(v.view) })) ?? [];
  // The host only supplies saved member IDs. A direct match is stricter than the Maven
  // report's transitive scope. Do not infer absence while the view list is unavailable.
  const comparable = design && views && listedViews.every(v => v.view);
  const visible = new Map<string, ViewDocument[]>();
  for (const { view } of listedViews) if (view) for (const member of view.memberIds) {
    const occurrences = visible.get(member) ?? [];
    occurrences.push(view);
    visible.set(member, occurrences);
  }
  const cited = new Set(design?.decisionIds);
  const rows = ids.map(key => {
    const r = requirements.get(key);
    const gaps: Gap[] = [];
    const scenarios = r ? proofsOf(m, r) : [];
    const { said, drawn, proving } = r ? resolversOf(m, r) : { said: [], drawn: [], proving: [] };
    const links = [...said, ...drawn, ...proving].map(target => ({
      id: target, name: names.get(target) ?? decisions.get(target),
    }));
    const showing = [...new Set(links.flatMap(link => link.name ? visible.get(link.id) ?? [] : []))];
    if (!r || links.some(l => !l.name)) gaps.push('unknown');
    if (r) {
      if (!r.criterion?.trim()) gaps.push('criterion');
      if (!links.length) gaps.push('resolver');
      if (!scenarios.length && !r.evidence?.trim()) gaps.push('evidence');
      if (comparable && links.some(l => l.name) &&
          !showing.length && !links.some(l => l.name && cited.has(l.id))) gaps.push('outside');
    }
    const parents = [...origins.get(key) ?? []].map(ref => analyses.get(ref)!);
    return { id: key, parents, showing, title: r ? requirementTitle(r) : key, r, links, scenarios, gaps };
  });
  return { source, designs, decisions, rows, listedViews };
}
