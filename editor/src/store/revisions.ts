import { Draft, title } from './design-review.js';
import { ModelStore, asList, type Element as Item } from './store.js';

function entries(s: ModelStore, a: Item, type: string, field: string) {
  return asList(a[field]).map(id => {
    const item = s.get(type, id);
    if (!item) throw Error('Missing ' + type + ' reference ' + id);
    return item;
  });
}

const requirements = (store: ModelStore, a: Item) => entries(store, a, 'requirements', 'requirementIds');

export function choices(local: ModelStore, reference: ModelStore | undefined, query: string, origin: string) {
  const sources = [{ name: 'Local', store: local }, { name: 'Reference', store: reference }];
  return sources.flatMap(({name, store}) => {
    if (!store || (origin && origin !== name)) return [];
    return store.all('functionalAnalyses').map(a => {
      const codes = asList(a.requirementIds).map(id => store.get('requirements', id)?.code || id);
      return { item: a, store, key: name + '/' + a.id, label: [name, title(a), ...codes].join(' · ') };
    });
  }).filter(x => x.label.toLowerCase().includes(query.trim().toLowerCase()));
}

function sameIds(a: unknown, b: unknown) {
  return JSON.stringify([...asList(a)].sort()) === JSON.stringify([...asList(b)].sort());
}

/** Copy analysis facts only. Never copy a foreign deployment, endpoint or grant. */
export function compareAnalysis(local: ModelStore, source: ModelStore, analysis: Item) {
  const draft = new Draft(local), conflicts: string[] = [];
  const remap = new Map<string,string>();
  const cases = entries(source, analysis, 'useCases', 'useCaseIds');
  const useCaseIds = cases.map(u => {
    const name = title(u);
    const previous = draft.find('useCases', name);
    if (previous && !draft.find('functionalAnalyses', title(analysis)))
      conflicts.push('Existing case with the same name: ' + name);
    if (previous && (previous.description ?? '') !== (u.description ?? ''))
      conflicts.push('Different case description: ' + name);
    const id = previous?.id ?? draft.add('useCases', name, { description: u.description ?? '' });
    remap.set(u.id, id);
    return id;
  });
  const seen = new Set<string>();
  const requirementIds = requirements(source, analysis).map(r => {
    const code = String(r.code || '').trim();
    if (!code || !r.criterion || seen.has(code)) throw Error('Missing criterion or missing/repeated code: ' + code);
    seen.add(code);
    const ids = asList(r.resolvedByIds).map(id => {
      const target = remap.get(id);
      if (!target) throw Error(code + ' has a resolver outside this analysis: ' + id);
      return target;
    });
    const matches = local.all('requirements').filter(x => x.code === code);
    const facts = { code, kind: r.kind ?? 'FUNCTIONAL', category: r.category ?? '', criterion: r.criterion,
      description: r.description ?? '', evidence: r.evidence ?? '' };
    if (matches.length) {
      const saved = matches[0];
      const differences = Object.entries(facts)
        .filter(([k,v]) => (saved[k] ?? (k === 'kind' ? 'FUNCTIONAL' : '')) !== v)
        .map(([k,v]) => k + ' · local: ' + (saved[k] ?? '') + ' · reference: ' + v);
      if (matches.length !== 1) differences.push('duplicate local code');
      if (title(saved) !== title(r)) differences.push('name');
      if (!sameIds(saved.resolvedByIds,ids)) differences.push('resolvers');
      if (differences.length) conflicts.push(code + ' differs · ' + differences.join(', '));
      else draft.review.lines.push('Already present · ' + code + ' · ' + saved.id);
      return saved.id;
    }
    draft.review.lines.push('Add ' + code + ' · ' + r.criterion);
    return draft.add('requirements', title(r), { ...facts, resolvedByIds: ids });
  });
  const existing = draft.find('functionalAnalyses', title(analysis));
  const metadata = { objective: analysis.objective ?? '', source: analysis.source ?? '', outOfScope: analysis.outOfScope ?? '' };
  if (existing) {
    if (!sameIds(useCaseIds,existing.useCaseIds) || !sameIds(requirementIds,existing.requirementIds)
      || Object.entries(metadata).some(([k,v]) => (existing[k] ?? '') !== v))
      conflicts.push('Different analysis with the same title: ' + title(analysis));
  } else draft.add('functionalAnalyses', title(analysis), { ...metadata, useCaseIds, requirementIds });
  if (conflicts.length) throw Error(conflicts.join('\n'));
  return draft.review;
}

export type Section = { view: string; comment?: string };
export function sections(hla?: Item): Section[] {
  return (hla?.views ?? []) as Section[];
}

/** Append a new design, keeping the previous evidence, decisions and annotations intact. */
export function architecture(local: ModelStore, previous: Item | undefined, name: string, summary: string,
                             analyses: string[], selected: string[], available: string[]) {
  if (!name || !summary || !analyses.length || !selected.length) throw Error('Choose a title, summary, analysis and views.');
  if (analyses.some(id => !local.has('functionalAnalyses',id))) throw Error('Analysis no longer available.');
  const draft = new Draft(local);
  const old = sections(previous);
  const views = old.filter(x => selected.includes(x.view));
  for (const section of old) if (!selected.includes(section.view)) draft.review.lines.push('Remove · ' + section.view);
  for (const view of selected) {
    if (!available.includes(view)) throw Error('Missing view: ' + view);
    const keep = old.some(x => x.view === view);
    if (!keep) views.push({ view });
    draft.review.lines.push((keep ? 'Keep · ' : 'Add · ') + view);
  }
  draft.add('hlas', name, { summary, analysisIds: analyses, views, decisionIds: asList(previous?.decisionIds) });
  return draft.review;
}
