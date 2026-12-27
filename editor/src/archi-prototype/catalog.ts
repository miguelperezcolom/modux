/**
 * The catalog as a free-form view sees it: every element a view can show, flattened out of the
 * projection, with the node kind it is drawn as. Kept apart from the shell so it is testable
 * without a DOM.
 */
import { infrastructure } from './infrastructure.js';
import type { BoundedContextRef, ModuxModel, OperationRef, OperationStepRef } from '../model.js';

/** A loose element's `elementType` → the node kind to draw it as. */
const LOOSE_KIND: Record<string, string> = {
  invariant: 'invariant', 'read-model': 'read-model', 'integration-event': 'integration-event',
};

/** Where each element kind lands in the projected model, so a member id resolves back to a node. */
export const RESOLVE_INDEX: { field: keyof ModuxModel; kind: string }[] = [
  { field: 'boundedContexts', kind: 'component' },
  { field: 'aggregates', kind: 'aggregate' },
  { field: 'entities', kind: 'entity' },
  { field: 'valueObjects', kind: 'value-object' },
  { field: 'actors', kind: 'person' },
  { field: 'looseUseCases', kind: 'usecase' },
  { field: 'workflows', kind: 'workflow' },
  { field: 'etlFlows', kind: 'etl-flow' },
  { field: 'apis', kind: 'api' },
  { field: 'proxyApis', kind: 'proxy-api' },
  { field: 'externalSystems', kind: 'external-system' },
  { field: 'identityProviders', kind: 'identity-provider' },
  { field: 'aiAgents', kind: 'ai-agent' },
  { field: 'mcpGateways', kind: 'mcp-gateway' },
  { field: 'rags', kind: 'rag' },
  { field: 'uiApps', kind: 'ui-app' },
  { field: 'pages', kind: 'page' },
  { field: 'services', kind: 'deployment' },
  { field: 'modules', kind: 'module' },
  { field: 'projections', kind: 'projector' },
  { field: 'sagas', kind: 'saga' },
  { field: 'systems', kind: 'system' },
  { field: 'models', kind: 'model' },
  { field: 'enums', kind: 'enum' },
  { field: 'codeTables', kind: 'code-table' },
  { field: 'featureSwitches', kind: 'feature-switch' },
  { field: 'transformations', kind: 'transformation' },
  { field: 'documents', kind: 'document' },
  { field: 'uis', kind: 'ui' },
  { field: 'uiShells', kind: 'ui-shell' },
  { field: 'mockups', kind: 'mockup' },
  { field: 'buttonGroups', kind: 'button-group' },
  { field: 'customCodes', kind: 'custom-code' },
  { field: 'urls', kind: 'url' },
  { field: 'domains', kind: 'dns-domain' },
  { field: 'areas', kind: 'area' },
  { field: 'contentTypes', kind: 'content-type' },
  { field: 'contentStores', kind: 'content-store' },
  { field: 'gateways', kind: 'gateway' },
  { field: 'modelMappings', kind: 'model-mapping' },
  { field: 'subscriptions', kind: 'subscription' },
  { field: 'eventAggregations', kind: 'event-aggregation' },
  { field: 'notifications', kind: 'notification' },
  { field: 'processes', kind: 'process' },
];

/** What a bounded context nests in the projection → the node kind to draw it as. */
const NESTED_INDEX: { field: keyof BoundedContextRef; kind: string }[] = [
  { field: 'useCases', kind: 'usecase' },
  { field: 'domainEvents', kind: 'event' },
  { field: 'applicationEvents', kind: 'event' },
  { field: 'integrationEvents', kind: 'integration-event' },
  { field: 'domainServices', kind: 'service' },
  { field: 'readModels', kind: 'read-model' },
  { field: 'queryServices', kind: 'query-service' },
  { field: 'scheduledTriggers', kind: 'scheduler' },
];
/** Store bucket of an element no context owns (`unownedElements`) → the node kind to draw it as. */
const UNOWNED_KIND: Record<string, string> = {
  domainEvents: 'event', applicationEvents: 'event', integrationEvents: 'integration-event',
  domainServices: 'service', readModels: 'read-model', queryServices: 'query-service',
  scheduledTriggers: 'scheduler',
};

/** One catalog element as a view sees it: what it is, what it is called, which context nests it. */
export interface CatalogEntry {
  id: string;
  kind: string;
  label: string;
  /** The bounded context that nests it, when it is context-scoped. */
  ownerId?: string;
  /** The `type` the rename-element command takes — from the list it came out of, not the kind. */
  renameType?: string;
  /** A free-standing element awaiting a parent (looseElements): it cannot be retyped or nested yet. */
  loose?: boolean;
  /** Store type, when the element can belong to a bounded context (set-element-context takes it). */
  contextType?: string;
}

/** Projection list → store type, for the elements a bounded context can own. */
const CONTEXT_TYPE_OF: Record<string, string> = {
  aggregates: 'aggregates', looseUseCases: 'useCases', useCases: 'useCases', projections: 'projections', sagas: 'sagas', subscriptions: 'subscriptions', eventAggregations: 'eventAggregations',
  domainEvents: 'domainEvents', applicationEvents: 'applicationEvents', integrationEvents: 'integrationEvents',
  domainServices: 'domainServices', readModels: 'readModels', queryServices: 'queryServices',
  scheduledTriggers: 'scheduledTriggers', contentTypes: 'contentTypes',
  uis: 'uis', codeTables: 'codeTables', featureSwitches: 'featureSwitches', uiApps: 'uiAdapters', documents: 'documents', notifications: 'notifications',
};

/**
 * Projection list → rename-element type. Keyed by where the element was found because the node
 * kind is lossy: domain and application events are both drawn as `event`.
 */
const RENAME_TYPE_OF: Record<string, string> = {
  boundedContexts: 'boundedContext', aggregates: 'aggregate', entities: 'entity', valueObjects: 'value-object',
  actors: 'actor', looseUseCases: 'use-case', useCases: 'use-case', workflows: 'workflow', etlFlows: 'etl-flow',
  apis: 'api', proxyApis: 'proxy-api', externalSystems: 'external-system', identityProviders: 'identity-provider',
  aiAgents: 'ai-agent', mcpGateways: 'mcp-gateway', rags: 'rag', uiApps: 'ui-app', pages: 'page',
  services: 'service', modules: 'module', projections: 'projection', sagas: 'saga', systems: 'system',
  models: 'model', enums: 'enum', gateways: 'gateway', subscriptions: 'subscription', eventAggregations: 'event-aggregation',
  notifications: 'notification', processes: 'process',
  domainEvents: 'domain-event', applicationEvents: 'application-event', integrationEvents: 'integration-event',
  domainServices: 'domain-service', readModels: 'read-model', queryServices: 'query-service',
  scheduledTriggers: 'scheduled-trigger', contentTypes: 'content-type', contentStores: 'content-store',
  uis: 'ui', uiShells: 'ui-shell', urls: 'url', domains: 'dns-domain', areas: 'area', codeTables: 'code-table', featureSwitches: 'feature-switch', documents: 'document',
  mockups: 'mockup', buttonGroups: 'button-group', customCodes: 'custom-code', transformations: 'transformation', modelMappings: 'model-mapping',
};

/** Every operation with a body: the ones of the aggregates and the ones of the domain services. */
export const allOperations = (m: ModuxModel): { op: OperationRef; ownerId: string; modelId?: string }[] => [
  ...(m.aggregates ?? []).flatMap((a) => (a.operations ?? []).map((op) => ({ op, ownerId: a.id, modelId: a.modelId }))),
  ...m.boundedContexts.flatMap((bc) => bc.domainServices ?? []).flatMap((d) => (d.operations ?? []).map((op) => ({ op, ownerId: d.id }))),
];
/** Every step of every operation, whatever it is inside of, with what holds it: the operation or another step. */
export interface PlacedStep { step: OperationStepRef; ownerId: string; branch?: 'then' | 'else' | 'body'; operation: OperationRef; aggregate: boolean; modelId?: string;
  /** What each loop it is in calls its element, and the model of that: the inner one first. */
  items: LoopItem[] }
export interface LoopItem { name: string; modelId: string }
/** The field a step sets: one of its aggregate, or one of the element a loop is at (`line.picked`). */
export function fieldSetBy(m: ModuxModel, at: PlacedStep): { id: string } | undefined {
  const named = at.step.fieldName ?? '', dot = named.lastIndexOf('.');
  const modelId = dot < 0 ? at.modelId : at.items.find((i) => i.name === named.slice(0, dot))?.modelId;
  return m.models?.find((x) => x.id === modelId)?.fields?.find((f) => f.name === named.slice(dot + 1));
}
export function operationSteps(m: ModuxModel): PlacedStep[] {
  return allOperations(m).flatMap(({ op, ownerId, modelId }) => {
    const aggregate = (m.aggregates ?? []).some((a) => a.id === ownerId);
    const listOf = (modelId: string | undefined, name: string) => m.models?.find((x) => x.id === modelId)?.fields?.find((f) => f.name === name && f.ref?.kind === 'model')?.ref?.id;
    // only a list of the aggregate, or one inside its elements: what is received does not change
    const inside = (step: OperationStepRef, items: LoopItem[]): LoopItem[] => {
      const list = step.collection?.trim() ?? '', dot = list.lastIndexOf('.');
      const of = listOf(dot < 0 ? modelId : items.find((i) => i.name === list.slice(0, dot))?.modelId, list.slice(dot + 1));
      return step.itemVar && of ? [{ name: step.itemVar, modelId: of }, ...items] : items;
    };
    const walk = (steps: OperationStepRef[] | undefined, holder: string, items: LoopItem[], branch?: PlacedStep['branch']): PlacedStep[] =>
      (steps ?? []).flatMap((step) => [{ step, ownerId: holder, branch, operation: op, aggregate, modelId, items },
        ...walk(step.then, step.id, items, 'then'), ...walk(step.else, step.id, items, 'else'), ...walk(step.body, step.id, inside(step, items), 'body')]);
    return walk(op.steps, op.id, []);
  });
}
/** Whether a step of an operation has others inside: a decision or a loop. */
export const holdsSteps = (m: ModuxModel, id: string): boolean => ['If', 'ForEach'].includes(operationSteps(m).find((x) => x.step.id === id)?.step.type ?? '');

/**
 * Every element of the catalog a view can show, once per id. The projection is denormalized —
 * top-level lists, lists nested in each context, loose and unowned elements — so this flattens it
 * back. It is what members resolve against, and what the catalog tree lists: one source, so the
 * tree never offers an element the view could not draw.
 */
const catalogCache = new WeakMap<ModuxModel, CatalogEntry[]>();
export function catalogEntries(m: ModuxModel): CatalogEntry[] {
  const cached = catalogCache.get(m);
  if (cached) return cached;
  const byId = new Map<string, CatalogEntry>();
  const put = (e: CatalogEntry) => { if (e.id && !byId.has(e.id)) byId.set(e.id, e); };
  const useCaseKind = (u: { policy?: boolean }, fallback: string) => (u.policy ? 'policy' : fallback);
  for (const { field, kind } of RESOLVE_INDEX) {
    for (const el of (m[field] as { id: string; name?: string; policy?: boolean }[] | undefined) ?? [])
      put({ id: el.id, kind: field === 'looseUseCases' ? useCaseKind(el, kind) : kind, label: el.name || el.id, renameType: RENAME_TYPE_OF[field], contextType: CONTEXT_TYPE_OF[field] });
  }
  const own = (id: string, contextId?: string) => { const e = byId.get(id); if (e && contextId) e.ownerId = contextId; };
  for (const a of [...(m.aggregates ?? []), ...(m.contentTypes ?? []), ...(m.uis ?? []), ...(m.codeTables ?? []), ...(m.featureSwitches ?? []), ...(m.modules ?? []),
    ...(m.projections ?? []), ...(m.sagas ?? []), ...(m.subscriptions ?? []), ...(m.eventAggregations ?? [])]) own(a.id, a.boundedContextId);
  for (const d of [...(m.documents ?? []), ...(m.notifications ?? []), ...(m.processes ?? []), ...(m.etlFlows ?? [])]) own(d.id, d.ownerBoundedContextId);
  for (const bc of m.boundedContexts ?? []) for (const id of bc.uiAppIds ?? []) own(id, bc.id);
  for (const bc of m.boundedContexts ?? []) {
    for (const { field, kind } of NESTED_INDEX) {
      for (const el of (bc[field] as { id: string; name?: string; policy?: boolean }[] | undefined) ?? [])
        put({ id: el.id, kind: field === 'useCases' ? useCaseKind(el, kind) : kind, label: el.name || el.id, ownerId: bc.id, renameType: RENAME_TYPE_OF[field], contextType: CONTEXT_TYPE_OF[field] });
    }
  }
  for (const el of m.unownedElements ?? []) {
    const kind = UNOWNED_KIND[el.type];
    if (kind) put({ id: el.id, kind, label: el.name || el.id, renameType: RENAME_TYPE_OF[el.type], contextType: CONTEXT_TYPE_OF[el.type] });
  }
  // A note is its text: it has nothing else to be called.
  for (const n of m.notes ?? []) put({ id: n.id, kind: 'note', label: n.text || n.id, renameType: 'note' });
  // API operations: owned by their API (drawn composed by it when both are on the view).
  for (const api of m.apis ?? [])
    for (const op of api.operations ?? []) put({ id: op.id, kind: 'api-operation', label: op.name || op.id, ownerId: api.id, renameType: 'api-operation' });
  // What an aggregate protects and what it does live inside it, and are drawn composed by it.
  for (const { kind, owners } of [
    { kind: 'invariant', owners: [...(m.aggregates ?? []), ...(m.entities ?? []), ...(m.valueObjects ?? [])] },
    { kind: 'operation', owners: [...(m.aggregates ?? []), ...m.boundedContexts.flatMap((bc) => bc.domainServices ?? [])] },
    { kind: 'query-operation', owners: m.boundedContexts.flatMap((bc) => bc.queryServices ?? []) },
  ] as { kind: string; owners: { id: string }[] }[]) for (const owner of owners)
    for (const el of (kind === 'invariant' ? (owner as { invariants?: { id: string; name: string }[] }).invariants : (owner as { operations?: { id: string; name: string }[] }).operations) ?? [])
      put({ id: el.id, kind, label: el.name || el.id, ownerId: owner.id, renameType: kind });
  const pieces = (kind: string, ownerId: string, list?: { id: string; name?: string }[]) => {
    for (const p of list ?? []) put({ id: p.id, kind, label: p.name || p.id, ownerId, renameType: kind });
  };
  for (const x of m.models ?? []) pieces('model-field', x.id, x.fields);
  for (const x of m.externalSystems ?? []) pieces('external-table', x.id, x.tables);
  for (const g of m.gateways ?? []) pieces('gateway-operation', g.id, g.operations);
  for (const u of [...m.boundedContexts.flatMap((bc) => bc.useCases ?? []), ...(m.looseUseCases ?? [])]) pieces('use-case-step', u.id, u.steps);
  for (const { step, ownerId } of operationSteps(m)) put({ id: step.id, kind: 'operation-step', label: step.name || step.id, ownerId, renameType: 'operation-step' });
  for (const g of m.workflowGateways ?? []) put({ id: g.id, kind: g.type === 'SPLIT' ? 'workflow-split' : 'workflow-join', label: g.name || g.id, renameType: 'workflow-gateway' });
  for (const w of m.workflows ?? []) for (const s of w.steps ?? []) put({ id: s.id, kind: 'workflow-step', label: s.name || s.id, ownerId: w.id, renameType: 'workflow-step' });
  // ArchiMate elements with no modux concept: drawn as `am:<concept>`, so the relation matrix applies.
  for (const ae of m.archimateElements ?? [])
    put({ id: ae.id, kind: `am:${ae.concept}`, label: ae.name || ae.id, renameType: 'archimate-element' });
  // a requirement is drawn as what it is in ArchiMate
  for (const r of m.requirements ?? []) put({ id: r.id, kind: 'am:Requirement', label: r.name || r.id, renameType: 'requirement' });
  for (const le of m.looseElements ?? []) put({ id: le.id, kind: LOOSE_KIND[le.elementType] ?? le.elementType, label: le.name || le.id, renameType: le.elementType, loose: true });
  for (const node of infrastructure(m).nodes) put(node);
  const entries = [...byId.values()];
  catalogCache.set(m, entries);
  return entries;
}

/** The change-element-type key of an entry (its rename type, except a policy), if it can be retyped at all. */
export function retypeKey(e: CatalogEntry): string | undefined {
  if (e.loose) return undefined;
  return e.kind === 'policy' ? 'policy' : e.renameType;
}
