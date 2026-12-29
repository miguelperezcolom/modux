import { catalogEntries } from '../archi-prototype/catalog.js';
import { impactOf } from '../archi-prototype/impact.js';
import { infrastructure } from '../archi-prototype/infrastructure.js';
import { project } from './project.js';
import { everything, fieldsOf, valueAt } from './schema.js';
import { asList, nested, type ModelStore } from './store.js';

export type Intent = 'presentation' | 'rule' | 'data' | 'contract' | 'architecture' | 'sensitive';
export type Reason = 'intent' | 'contract' | 'data' | 'security' | 'scope' | 'uncertain' | 'scenarios' | 'governance';
export type Check = 'visual' | 'validate' | 'generate' | 'scenarios' | 'invariants' | 'contracts'
  | 'migration' | 'permissions' | 'architecture' | 'rollback' | 'approval' | 'documentation';
export interface Ref { id: string; name: string }

const contracts = new Set(['api', 'api-operation', 'proxy-api', 'gateway', 'gateway-operation',
  'integration-event', 'subscription', 'external-system', 'topic', 'broker']);
const data = new Set(['database', 'model', 'model-field', 'external-table', 'read-model', 'projector',
  'model-mapping', 'etl-flow', 'aggregate', 'entity', 'value-object', 'code-table']);
const security = new Set(['identity-provider', 'mcp-gateway', 'ai-agent', 'rag']);
const compare = (a: string, b: string) => a < b ? -1 : a > b ? 1 : 0;
const byId = (a: { id: string }, b: { id: string }) => compare(a.id, b.id);
const refs = (items: Ref[] = []) => items.map(({ id, name }) => ({ id, name })).sort(byId);

/** A review plan, never approval or test evidence. Text, labels and example data do not establish links. */
export function evolvePlan(store: ModelStore, id: string, intent: Intent) {
  const model = project(store);
  const catalog = new Map(catalogEntries(model).map(e => [e.id, e]));
  const root = catalog.get(id);
  if (!root || !id.trim()) throw Error('Missing evolution target');
  // The drawing index keeps just one row for an ID. Check the original pieces before following it.
  let matches = Number(infrastructure(model).nodes.some(node => node.id === id));
  for (const piece of everything(store)) {
    if (piece.id === id && ++matches > 1) throw Error('Ambiguous evolution target');
  }
  const impact = impactOf(model, id)!;
  // An acceptance change also needs review by each declared implementation.
  const implementations = new Set(asList(store.get('requirements', id)?.resolvedByIds));
  const affected = impact.affected.map(({ element: { id, label, kind }, possible, distance }) =>
    ({ id, label, kind, possible, distance }));
  const reached = new Map(affected.map(item => [item.id, item]));
  function confirmed(ref: string, distance: number) {
    const entry = catalog.get(ref);
    if (!entry || ref === id) return;
    const previous = reached.get(ref);
    if (previous) {
      previous.distance = previous.possible ? distance : Math.min(previous.distance, distance);
      previous.possible = false;
    } else {
      const row = { id: ref, label: entry.label, kind: entry.kind, possible: false, distance };
      affected.push(row);
      reached.set(ref, row);
    }
  }
  for (const ref of implementations) confirmed(ref, 1);
  // A published operation can target a case that has no REST endpoint of its own.
  const exposed = new Set(implementations);
  if (store.has('useCases', id)) exposed.add(id);
  for (const check of impact.checks) if (check.scenario.requirementIds?.includes(id)) exposed.add(check.useCase.id);
  if (exposed.size) for (const api of model.apis ?? []) for (const op of api.operations ?? []) {
    if (!op.targetUseCaseId || !exposed.has(op.targetUseCaseId)) continue;
    const distance = op.targetUseCaseId === id ? 1 : 2;
    confirmed(op.id, distance);
    confirmed(api.id, distance + 1);
  }
  affected.sort((a, b) =>
      Number(a.possible) - Number(b.possible) || a.distance - b.distance || byId(a, b));
  const scenarios = impact.checks.map(({ useCase, scenario }) =>
    ({ id: scenario.id, name: scenario.name || scenario.id, ownerId: useCase.id }));
  // Regression coverage includes every example of a direct resolver. This
  // does not change the set of requirements each scenario claims to prove.
  const existing = new Set(impact.checks.map(check => check.scenario));
  for (const uc of [...model.boundedContexts.flatMap(c => c.useCases ?? []), ...(model.looseUseCases ?? [])]) {
    if (!implementations.has(uc.id)) continue;
    for (const scenario of uc.scenarios ?? []) {
      if (!existing.has(scenario)) scenarios.push({ id: scenario.id, name: scenario.name || scenario.id, ownerId: uc.id });
    }
  }
  scenarios.sort((a, b) => compare(a.ownerId, b.ownerId) || byId(a, b));

  // The documentation review includes possible links. Only directed impacts raise specific risk flags.
  const relevant = new Set([id, ...affected.map(e => e.id)]);
  for (const { useCase, scenario } of impact.checks) {
    relevant.add(useCase.id);
    for (const ref of scenario.requirementIds ?? []) relevant.add(ref);
  }
  const analyses = refs(model.functionalAnalyses?.filter(a =>
    a.useCaseIds.some(x => relevant.has(x)) || a.requirementIds.some(x => relevant.has(x))));
  const analysisIds = new Set(analyses.map(a => a.id));
  for (const analysis of analysisIds) relevant.add(analysis);
  const designs = refs(model.hlas?.filter(h => h.analysisIds.some(x => analysisIds.has(x))));
  for (const h of designs) relevant.add(h.id);
  const cited = new Set<string>();
  for (const type of store.types()) for (const item of store.all(type)) {
    if (relevant.has(item.id)) for (const ref of asList(item.decisionIds)) cited.add(ref);
  }
  // For targets without decisionIds, use only the explicit source marker written by the review.
  const sourcePrefix = 'modux:target:';
  for (const decision of store.all('decisions')) {
    const source = decision.source;
    if (typeof source === 'string' && source.startsWith(sourcePrefix) && relevant.has(source.slice(sourcePrefix.length))) {
      cited.add(decision.id);
    }
  }
  const decisions = refs(model.decisions?.filter(d => cited.has(d.id)));

  const certain = [root, ...affected.filter(e => !e.possible)];
  const kinds = new Set(certain.map(e => e.kind));
  const includes = (group: Set<string>) => certain.some(e => group.has(e.kind));
  const contexts = new Set<string>();
  for (const e of certain) {
    // Operations and fields may be several levels below their context.
    let at = catalog.get(e.id);
    const visited = new Set<string>();
    while (at && !visited.has(at.id)) {
      if (at.kind === 'component') contexts.add(at.id);
      visited.add(at.id);
      at = at.ownerId ? catalog.get(at.ownerId) : undefined;
    }
  }
  const ids = new Set(certain.map(e => e.id));
  for (const check of impact.checks) ids.add(check.useCase.id);
  const cases = [...ids].flatMap(ref => store.get('useCases', ref) ?? []);
  const external = intent === 'contract' || includes(contracts) || cases.some(u =>
    [u.exposedAsRest, u.exposedAsGrpc, u.exposedAsAsync, u.exposedAsSoap, u.exposedAsMcp].includes(true));
  const stored = intent === 'data' || includes(data);
  // A use case consumes its request/response even though impact travels *from* a model to its consumers.
  const shapes = new Set(certain.filter(e => e.kind === 'model').map(e => e.id));
  // Check schema-declared payload links on both roots and nested operations.
  for (const piece of everything(store)) {
    if (!ids.has(piece.id) && !ids.has(piece.rootId)) continue;
    if (piece.type === 'models') shapes.add(piece.rootId);
    const item = valueAt(store.get(piece.type, piece.rootId), piece.path) as Record<string, unknown>;
    for (const field of fieldsOf(piece.def)) {
      if (!/(?:^model|Model)Ids?$/.test(field.name)) continue;
      const link = item[field.name];
      for (const ref of typeof link === 'string' ? [link] : asList(link)) {
        const shape = /[rR]eadModel/.test(field.name) ? store.get('readModels', ref)?.modelId : ref;
        if (typeof shape === 'string') shapes.add(shape);
      }
    }
  }
  // Iterating a Set visits new entries once, even with recursive references.
  for (const shape of shapes) {
    const item = store.get('models', shape);
    for (const mixin of asList(item?.mixinModelIds)) shapes.add(mixin);
    for (const field of nested(item?.fields)) if (typeof field.modelId === 'string') shapes.add(field.modelId);
  }
  const sensitive = intent === 'sensitive' || includes(security)
    || cases.some(u => u.permissionId || u.approvalRoleId || u.publicAccess === true
      || asList(u.allowedRoles).length || asList(u.allowedScopes).length)
    || [...shapes].some(shape => nested(store.get('models', shape)?.fields)
      .some(f => f.piiClassification === 'PII' || f.piiClassification === 'SENSITIVE'));
  const scope = contexts.size > 1 || certain.filter(e => e.kind === 'deployment').length > 1;
  const uncertain = affected.some(e => e.possible);
  const architecture = intent === 'architecture' || scope || kinds.has('deployment') || kinds.has('component');
  const critical = external || sensitive || intent === 'architecture';
  // Mere context membership is a reminder, unlike an explicit but unconfirmed relation.
  const speculative = impact.affected.some(e => reached.get(e.element.id)?.possible && !(e.element.kind === 'component' && e.via?.reason === 'owner'));
  const level: 'LOCAL' | 'COORDINATED' | 'CRITICAL' = critical ? 'CRITICAL'
    : stored || architecture || speculative ? 'COORDINATED' : 'LOCAL';

  const reasons: Reason[] = ['intent'];
  const checks: Check[] = ['validate', 'generate'];
  if (intent === 'presentation' || kinds.has('page') || kinds.has('ui-app')) checks.push('visual');
  if (intent !== 'presentation' || scenarios.length || level !== 'LOCAL') checks.push('scenarios');
  if (intent === 'rule' || kinds.has('aggregate') || kinds.has('invariant')) checks.push('invariants');
  if (external) { reasons.push('contract'); checks.push('contracts'); }
  if (stored) { reasons.push('data'); checks.push('migration'); }
  if (sensitive) { reasons.push('security'); checks.push('permissions'); }
  if (scope) reasons.push('scope');
  if (uncertain) reasons.push('uncertain');
  if (scenarios.length) reasons.push('scenarios');
  if (architecture || speculative) checks.push('architecture');
  if (level !== 'LOCAL') checks.push('rollback', 'approval');
  if (decisions.length || designs.length || analyses.length) reasons.push('governance');
  if (level !== 'LOCAL' || reasons.includes('governance') || kinds.has('document')) checks.push('documentation');
  return { level, reasons, checks, affected, scenarios, analyses, designs, decisions };
}
