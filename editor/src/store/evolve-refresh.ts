import { type Draft, title } from './design-review.js';
import { everything, valueAt, type Path } from './schema.js';
import { asList, nested, type Element, type ModelStore } from './store.js';

function refs(item: Element, field: string) {
  const values = item[field] ?? [];
  if (!Array.isArray(values) || values.some(v => typeof v !== 'string' || !v.trim()))
    throw Error('Check links on ' + item.id + ' · ' + field);
  return values as string[];
}

/** Follow explicit IDs, and only replace exact mirrors of the pre-edit text.
 * Runtime behaviour, evidence and authored alternatives remain under their owners' control. */
export function refreshArtifacts(source: ModelStore, draft: Draft, target: string, fillMissing: boolean,
                                 proposal?: string) {
  const { copy, review } = draft;
  const gap = (message: string) => review.lines.push('Review · ' + message);
  const counts = new Map<string, number>();
  for (const piece of everything(source)) counts.set(piece.id, (counts.get(piece.id) ?? 0) + 1);
  function unique(id: string) {
    if (!id || counts.get(id) !== 1) throw Error('Missing or ambiguous linked ID: ' + id);
  }
  function change(type: string, root: Element, path: Path, value: string | string[]) {
    unique(root.id);
    const before = valueAt(root, path);
    if (before === value) return;
    draft.send({ kind: 'set-element-field', type, id: root.id, path, value });
    review.lines.push('Refresh · ' + title(root) + ' [' + root.id + '] · ' + path.join('.')
      + ' · ' + (JSON.stringify(before) ?? '(unset)') + ' → ' + JSON.stringify(value));
  }

  const requirement = source.get('requirements', target);
  const cases = new Set<string>();
  if (source.has('useCases', target)) cases.add(target);
  if (requirement) {
    for (const ref of refs(requirement, 'resolvedByIds')) {
      if (source.has('useCases', ref)) cases.add(ref);
      else gap('Inspect resolver [' + ref + '] for ' + title(requirement));
    }
    if (requirement.evidence && requirement.criterion !== copy.get('requirements', target)?.criterion)
      gap('Recheck previous evidence for [' + target + '] against the new criterion.');
  }

  // Group in the same store order as Design review's linkedCriteria.
  const linked = new Map<string, Element[]>();
  for (const r of source.all('requirements')) for (const id of new Set(asList(r.resolvedByIds))) {
    if (!cases.has(id)) continue;
    unique(r.id);
    refs(r, 'resolvedByIds');
    const list = linked.get(id) ?? [];
    list.push(r);
    linked.set(id, list);
  }
  for (const id of cases) {
    unique(id);
    const uc = source.get('useCases', id)!;
    const requirements = linked.get(id) ?? [];
    if (!requirements.length || copy.get('useCases', id)?.description !== uc.description) continue;
    const criteria = (store: ModelStore) => requirements.map(r => {
      const current = store.get('requirements', r.id)!;
      return [current.code, current.criterion].filter(Boolean).join(' ');
    });
    if (requirements.some(r => [r.code, r.criterion].some(v => v !== undefined && typeof v !== 'string')))
      throw Error('Check criteria linked to ' + id);
    const before = criteria(source);
    // A linked requirement with neither code nor criterion contributes no prose.
    // Support both the legacy blank-line representation and its compact mirror.
    const compact = (lines: string[]) => lines.filter(Boolean).join('\n');
    const exact = !!uc.description && (uc.description === before.join('\n') || uc.description === compact(before));
    const next = compact(criteria(copy));
    if (next === uc.description) continue;
    if (next.trim() && (exact || (fillMissing && (uc.description === undefined || uc.description === '')
        && requirements.some(r => copy.get('requirements', r.id)?.criterion))))
      change('useCases', uc, ['description'], next);
    else if (requirements.length === 1 && uc.description && uc.description === requirement?.criterion)
      change('useCases', uc, ['description'], String(copy.get('requirements', target)!.criterion));
    else gap('Check description of [' + id + '] against linked criteria.');
  }

  // Text-only scenarios can mirror one criterion. Adding text to a structured
  // example would prevent the generator from running the example.
  if (requirement) {
    const next = copy.get('requirements', target)!.criterion;
    for (const uc of source.all('useCases')) for (const scenario of nested(uc.scenarios)) {
      if (!asList(scenario.requirementIds).includes(target)) continue;
      if (scenario.id && refs(scenario, 'requirementIds').length === 1
          && typeof next === 'string' && scenario.text && scenario.text === requirement.criterion
          && !scenario.given && !scenario.when && !scenario.then && !scenario.result) {
        if (next === scenario.text) continue;
        unique(scenario.id);
        change('useCases', uc, ['scenarios', scenario.id, 'text'], next);
      } else gap('Check scenario [' + uc.id + '/' + title(scenario) + '] against the criterion.');
    }
  }

  for (const api of source.all('apis')) for (const operation of nested(api.operations)) {
    const id = operation.targetUseCaseId;
    if (typeof id !== 'string' || !cases.has(id)) continue;
    const previous = source.get('useCases', id)!.description;
    const next = copy.get('useCases', id)!.description;
    if (operation.id && !api.publishedByExternalSystemId && !operation.targetQueryOperationId
        && previous && operation.description === previous && typeof next === 'string') {
      if (next === operation.description) continue;
      unique(operation.id);
      change('apis', api, ['operations', operation.id, 'description'], next);
    } else if (operation.description !== next || !next)
      gap('Check API description [' + api.id + '/' + title(operation) + '] against [' + id + '].');
  }

  // A shared requirement can deliberately omit some cases from individual analyses.
  const owners = requirement ? source.all('functionalAnalyses').filter(a => asList(a.requirementIds).includes(target)) : [];
  for (const analysis of owners) {
    const ids = refs(analysis, 'useCaseIds');
    const missing = [...cases].filter(id => !ids.includes(id));
    if (!missing.length) continue;
    const published = source.all('hlas').some(h => asList(h.analysisIds).includes(analysis.id)
      && (h.acceptance || h.retirement || h.governance || h.baseline));
    if (owners.length === 1 && !analysis.outOfScope && !published)
      change('functionalAnalyses', analysis, ['useCaseIds'], [...ids, ...missing]);
    else gap('Confirm scope of AF [' + analysis.id + '] for cases ' + missing.join(', '));
  }
  if (proposal) {
    // A resolver can participate in unrelated analyses. Only the analysis
    // naming the target itself can establish a destination for its new ADR.
    const analyses = new Set(copy.all('functionalAnalyses').filter(a =>
      asList(a.requirementIds).includes(target) || asList(a.useCaseIds).includes(target)).map(a => a.id));
    const designs = copy.all('hlas').filter(h => asList(h.analysisIds).some(id => analyses.has(id)));
    const h = designs[0];
    if (analyses.size === 1 && designs.length === 1 && !h.acceptance && !h.retirement && !h.governance && !h.baseline) {
      change('hlas', h, ['decisionIds'], [...refs(h, 'decisionIds'), proposal]);
    } else gap('Choose an HLA explicitly for the proposed ADR [' + proposal + '].');
  }
  if (!review.commands.length) review.lines.push('No derived catalog edits for [' + target + '].');
}
