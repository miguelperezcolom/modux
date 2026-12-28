/**
 * The projection: the store's shape (one bucket per element type) turned into
 * the denormalized shape the editor draws from (`model.ts`).
 *
 * The Java original is `EditorModelProjection`, 951 lines. A large part of that
 * file is scoping work — deciding which bounded contexts belong to the *current*
 * project by walking services and modules, and hiding the ones wired elsewhere.
 * With one project per repository that whole question disappears: everything in
 * the tree belongs to the project, because the tree is the project.
 *
 * COVERAGE: the core block — bounded contexts and what they own, the context
 * map, actors, services and modules, APIs, the read side, flows, and the canvas
 * furniture — plus the UI block, which lives in `project-ui.ts` because it
 * answers a different question and is the half that keeps moving, and the
 * orchestration block (`project-orchestration.ts`). What is left unprojected is
 * `processes`, which have a view of their own, and `deployments`.
 * `projectedTypes()` reports what is covered, so a host can tell the difference
 * between "empty" and "not ported" — and say so rather than draw a blank.
 */

import type {
  AggregateRef,
  ApplicationEventRef,
  BoundedContextRef,
  ContextMapRelation,
  DomainEventRef,
  DomainServiceRef,
  EntityRef,
  FlowRef,
  InvariantRef,
  ModelFieldRef,
  ModuxModel,
  OperationRef,
  OperationStepRef,
  ReadModelRef,
  ScenarioFactRef,
  UseCaseRef,
  ValueObjectRef,
} from '../model.js';
import { CATALOG_PROJECTED_TYPES, projectCatalog } from './project-catalog.js';
import { ORCHESTRATION_PROJECTED_TYPES, projectOrchestration } from './project-orchestration.js';
import { projectUi, UI_PROJECTED_TYPES } from './project-ui.js';
import { asList, type Element, type ModelStore } from './store.js';

/** Element types this projection reads. Anything else in the tree is passed over. */
export function projectedTypes(): string[] {
  return [
    'projects', 'services', 'modules', 'boundedContexts', 'aggregates', 'entities',
    'valueObjects', 'useCases', 'domainEvents', 'applicationEvents', 'integrationEvents', 'domainServices',
    'readModels', 'models', 'contextMapRelations', 'archimateRelations', 'archimateElements', 'requirements', 'functionalAnalyses', 'hlas', 'workshops', 'stories', 'decisions', 'roles', 'externalSystems', 'systems', 'cdcs',
    'notes', 'areas', 'urls', 'views', 'apis', 'proxyApis', 'queryServices', 'projections',
    'scheduledTriggers', 'flows', 'looseElements', 'contentTypes', 'contentStores', 'domains', 'uiShells', 'codeTables', 'featureSwitches',
    ...UI_PROJECTED_TYPES,
    ...ORCHESTRATION_PROJECTED_TYPES,
    ...CATALOG_PROJECTED_TYPES,
  ];
}

/** Types present in the store that the projection does not read yet. */
export function unprojectedTypes(store: ModelStore): string[] {
  const covered = new Set(projectedTypes());
  return store.types().filter((type) => !covered.has(type)).sort();
}

export function project(store: ModelStore): ModuxModel {
  const owner = ownerIndex(store);

  return {
    boundedContexts: store.all('boundedContexts').map((bc) => boundedContext(bc, owner)),
    relations: store.all('contextMapRelations').map(relation),
    aggregates: store.all('aggregates').map((a) => aggregate(a, owner)),
    // Use cases with no owning context: they only nest under a context, so they'd vanish. Surface
    // them here for the canvas to draw top-level with a «sin asociar» badge until composed.
    looseUseCases: store.all('useCases').filter((u) => !owner.of.get(u.id)).map(useCase),
    unownedElements: CONTEXT_SCOPED_TYPES.filter((type) => NESTED_ONLY.has(type)).flatMap((type) =>
      store.all(type).filter((e) => !owner.of.get(e.id)).map((e) => ({
        type,
        ...(type === 'integrationEvents' ? integrationEvent(e) : type === 'domainEvents' ? domainEvent(e) : named(e)),
      }))),
    looseElements: store.all('looseElements').map((e) => ({
      id: e.id,
      name: str(e.name) ?? '',
      elementType: str(e.elementType) ?? '',
    })),
    entities: store.all('entities').map(entity),
    valueObjects: store.all('valueObjects').map((vo) => valueObject(vo, owner)),
    externalSystems: store.all('externalSystems').map((x) => ({
      ...named(x),
      gatewayId: str(x.gatewayId),
      useCases: nestedNamed(x.useCases),
      tables: (Array.isArray(x.tables) ? (x.tables as Element[]) : []).map((tb) => ({ id: tb.id, name: name(tb), changeCapture: str(tb.changeCapture), modelId: str(tb.modelId) })),
      mcpServers: nestedNamed(x.mcpServers),
    })),
    systems: store.all('systems').map((s) => ({
      id: s.id,
      name: name(s),
      parentSystemId: str(s.parentSystemId),
    })),
    cdcs: store.all('cdcs').map(named),
    services: store.all('services').map((s) => ({
      id: s.id,
      name: name(s),
      moduleIds: asList(s.moduleIds),
      database: str(s.database),
      outboxEnabled: s.outboxEnabled === true,
      outboxEncryptionEnabled: s.outboxEncryptionEnabled === true,
      port: typeof s.port === 'number' ? s.port : undefined,
      urlIds: asList(s.urlIds),
      gatewayIds: asList(s.gatewayIds),
    })),
    modules: store.all('modules').map((m) => ({
      id: m.id,
      name: name(m),
      boundedContextId: str(m.boundedContextId) ?? '',
      main: m.main === true,
    })),
    // an actor is a `roles` element in the store — `RoleEntity` on the Java side
    actors: store.all('roles').map((r) => ({ ...named(r), ...(r.anonymous === true ? { anonymous: true } : {}) })),
    models: store.all('models').map((m) => ({
      id: m.id,
      name: name(m),
      fields: (Array.isArray(m.fields) ? (m.fields as Element[]) : []).map((f) => ({
        id: f.id,
        name: name(f),
        type: str(f.type),
        ...(str(f.contentTypeId) ? { contentTypeId: str(f.contentTypeId) } : {}),
        ...(fieldRef(f) ? { ref: fieldRef(f) } : {}),
        ...(str(f.piiClassification) ? { piiClassification: str(f.piiClassification) } : {}),
        ...(f.collection === true ? { collection: true } : {}),
        ...validations(f),
      })),
    })),
    contentTypes: store.all('contentTypes').map((c) => ({
      id: c.id,
      name: name(c),
      boundedContextId: str(c.boundedContextId),
      contentStoreId: str(c.contentStoreId),
    })),
    contentStores: store.all('contentStores').map(named),
    notes: store.all('notes').map((n) => ({
      id: n.id,
      text: str(n.text) ?? '',
      // elements only: the edge refs are view coordinates and the editor reads them per view
      targetIds: asList(n.targetIds),
    })),
    areas: store.all('areas').map((a) => ({ id: a.id, name: str(a.title) ?? name(a) })),
    urls: store.all('urls').map((u) => ({ id: u.id, name: name(u), uri: str(u.url) ?? '', url: str(u.url) })),
    domains: store.all('domains').map((d) => ({
      id: d.id,
      name: name(d),
      provider: str(d.provider),
      records: (Array.isArray(d.records) ? (d.records as Record<string, unknown>[]) : []).map((r) => ({
        name: str(r.name), type: str(r.type), value: str(r.value), purpose: str(r.purpose),
      })),
    })),
    uiShells: store.all('uiShells').map((s) => ({
      id: s.id,
      name: name(s),
      title: str(s.title),
      url: str(s.url),
      designSystem: str(s.designSystem),
      serviceIds: asList(s.serviceIds),
    })),
    featureSwitches: store.all('featureSwitches').map((f) => ({
      id: f.id,
      name: name(f),
      boundedContextId: str(f.boundedContextId),
      type: str(f.type),
      defaultValue: f.defaultValue === undefined || f.defaultValue === null ? undefined : String(f.defaultValue),
    })),
    codeTables: store.all('codeTables').map((c) => ({
      id: c.id,
      name: name(c),
      boundedContextId: str(c.boundedContextId),
      fields: (Array.isArray(c.fields) ? (c.fields as Element[]) : []).map((f) => ({ id: f.id, name: name(f), type: str(f.type) })),
    })),
    requirements: store.all('requirements').map((r) => ({
      id: r.id, name: name(r), code: str(r.code), kind: r.kind === 'NON_FUNCTIONAL' ? 'NON_FUNCTIONAL' as const : 'FUNCTIONAL' as const,
      category: str(r.category), criterion: str(r.criterion), resolvedByIds: asList(r.resolvedByIds), evidence: str(r.evidence),
    })),
    functionalAnalyses: store.all('functionalAnalyses').map((a) => ({
      id: a.id, name: name(a), objective: str(a.objective), outOfScope: str(a.outOfScope), source: str(a.source),
      requirementIds: asList(a.requirementIds), useCaseIds: asList(a.useCaseIds),
    })),
    decisions: store.all('decisions').map((d) => ({ id: d.id, name: name(d) })),
    stories: store.all('stories').map((s) => ({ id: s.id, name: name(s) })),
    workshops: store.all('workshops').map((w) => ({ id: w.id, name: name(w) })),
    hlas: store.all('hlas').map((h) => ({
      id: h.id, name: name(h), summary: str(h.summary), reviewProfiles: asList(h.reviewProfiles),
      acceptance: str(h.acceptance),
      maintenance: str(h.maintenance),
      retirement: str(h.retirement),
      revision: str(h.revision),
      stakeholders: str(h.stakeholders),
      constraints: str(h.constraints),
      baseline: str(h.baseline),
      target: str(h.target),
      gaps: str(h.gaps),
      roadmap: str(h.roadmap),
      risks: str(h.risks),
      governance: str(h.governance),
      runtimeNotes: str(h.runtimeNotes),
      analysisIds: asList(h.analysisIds), decisionIds: asList(h.decisionIds),
      views: (Array.isArray(h.views) ? (h.views as Record<string, unknown>[]) : []).map((v) => ({ view: String(v.view ?? ''), ...(str(v.comment) ? { comment: str(v.comment) } : {}) })),
    })),
    archimateElements: store.all('archimateElements').map((e) => ({
      id: e.id,
      name: name(e),
      concept: str(e.concept) ?? '',
      ...(str(e.description) ? { description: str(e.description) } : {}),
    })),
    archimateRelations: store.all('archimateRelations').map((r) => ({
      id: r.id,
      sourceId: str(r.sourceId) ?? '',
      targetId: str(r.targetId) ?? '',
      type: str(r.type) ?? '',
      label: str(r.label) ?? str(r.name),
      nature: r.nature === 'intent' || r.nature === 'fact' ? r.nature : undefined,
    })),
    flows: store.all('flows').map((f) => flow(f, owner)).filter(isDrawable),
    ...projectUi(store),
    ...projectOrchestration(store),
    ...projectCatalog(store),
  };
}

/**
 * A flow's TARGET is stored; its SOURCE is not — it is whichever context owns whatever fires the
 * flow. Deriving it rather than storing it is what keeps the two from disagreeing: move an
 * aggregate to another context and every flow it triggers follows, with nothing to update.
 *
 * Mirrors `FlowContextMapCoherenceService.analyzeOne` on the Java side.
 */
function flow(f: Element, owner: OwnerIndex): FlowRef {
  const trigger = str(f.triggerAggregateId) ?? str(f.triggerDomainServiceId) ?? str(f.triggerUseCaseId);
  return {
    id: f.id,
    name: name(f),
    sourceId: (trigger ? owner.of.get(trigger) : undefined) ?? '',
    targetId: str(f.targetBoundedContextId) ?? '',
    archetype: f.archetype as FlowRef['archetype'],
    triggerAggregateId: str(f.triggerAggregateId),
    triggerEvent: str(f.triggerEvent),
    targetUseCaseId: str(f.targetUseCaseId),
    readModelName: str(f.readModelName),
  };
}

/** A flow missing either end is not an edge yet; the canvas has nothing to draw it between. */
const isDrawable = (f: FlowRef) => Boolean(f.sourceId && f.targetId);

/**
 * Which bounded context owns each element.
 *
 * The store records ownership in two directions depending on the type — a
 * context lists its aggregate ids, while a use case may instead name its
 * context. Indexing both once here keeps every projection below a lookup.
 */
/** Types whose elements belong to a bounded context — listed by it, or naming it themselves. */
const CONTEXT_SCOPED_TYPES = ['useCases', 'domainEvents', 'applicationEvents', 'integrationEvents', 'domainServices',
  'readModels', 'queryServices', 'projections', 'scheduledTriggers'] as const;

/**
 * The context-scoped types that are reachable ONLY through their owning context in the projection
 * (use cases have `looseUseCases`, projections are top-level).
 */
const NESTED_ONLY = new Set(['domainEvents', 'applicationEvents', 'integrationEvents', 'domainServices',
  'readModels', 'queryServices', 'scheduledTriggers']);

type ContextChildren = Partial<Record<typeof CONTEXT_SCOPED_TYPES[number], Element[]>>;

interface OwnerIndex {
  /** Nested buckets in store order. Rebuilt on each projection, including undo and reload. */
  children: Map<string, ContextChildren>;
  /** First service deploying a module from each context. */
  service: Map<string | number, string>;
  /** element id → bounded context id */
  of: Map<string, string>;
  /** value object id → aggregate id (a VO lives in an aggregate's valueObjectIds, not a context's). */
  voAgg: Map<string, string>;
}

function ownerIndex(store: ModelStore): OwnerIndex {
  const of = new Map<string, string>();
  for (const context of store.all('boundedContexts')) {
    for (const field of ['aggregateIds', 'useCaseIds', 'valueObjectIds', 'domainEventIds', 'readModelIds',
      'domainServiceIds', 'applicationEventIds', 'projectionIds', 'scheduledTriggerIds']) {
      for (const id of asList(context[field])) of.set(id, context.id);
    }
  }
  // the other direction: elements that name their context themselves
  for (const type of CONTEXT_SCOPED_TYPES) {
    for (const element of store.all(type)) {
      const declared = str(element.boundedContextId);
      if (declared) of.set(element.id, declared);
    }
  }
  // A value object's owner is the AGGREGATE that lists it — not a context. Resolved separately so
  // vo.aggregateId is real (it was always '' before, which hid VO ownership and free-standing state).
  const voAgg = new Map<string, string>();
  for (const agg of store.all('aggregates')) {
    for (const voId of asList(agg.valueObjectIds)) voAgg.set(voId, agg.id);
  }
  // Resolve both ownership directions before grouping. Filtering each bucket for each
  // context used to rescan the entire model on a single rename.
  const children = new Map<string, ContextChildren>();
  for (const type of CONTEXT_SCOPED_TYPES) {
    if (type !== 'useCases' && !NESTED_ONLY.has(type)) continue;
    for (const element of store.all(type)) {
      const id = of.get(element.id);
      if (id === undefined) continue;
      let group = children.get(id);
      if (!group) {
        group = {};
        children.set(id, group);
      }
      (group[type] ??= []).push(element);
    }
  }
  const service = new Map<string | number, string>();
  for (const s of store.all('services')) {
    for (const moduleId of asList(s.moduleIds)) {
      const id = store.get('modules', moduleId)?.boundedContextId;
      if ((typeof id === 'string' || typeof id === 'number') && !service.has(id)) service.set(id, s.id);
    }
  }
  return { of, voAgg, children, service };
}

function boundedContext(bc: Element, owner: OwnerIndex): BoundedContextRef {
  const members = owner.children.get(bc.id);
  return {
    id: bc.id,
    name: name(bc),
    subdomainType: bc.subdomainType as BoundedContextRef['subdomainType'],
    parentSystemId: str(bc.parentSystemId),
    serviceId: owner.service.get(bc.id),
    identityProviderId: str(bc.identityProviderId),
    uiAppIds: asList(bc.uiAdapterIds),
    useCases: (members?.useCases ?? []).map(useCase),
    domainEvents: (members?.domainEvents ?? []).map(domainEvent),
    applicationEvents: (members?.applicationEvents ?? []).map(named) as ApplicationEventRef[],
    integrationEvents: (members?.integrationEvents ?? []).map(integrationEvent),
    domainServices: (members?.domainServices ?? []).map((d): DomainServiceRef => ({ ...named(d), operations: operations(d) })),
    readModels: (members?.readModels ?? []).map((rm) => ({
      id: rm.id,
      name: name(rm),
      aggregateId: str(rm.aggregateId),
      modelId: str(rm.modelId),
    })) as ReadModelRef[],
    queryServices: (members?.queryServices ?? []).map((qs) => ({
      id: qs.id,
      name: name(qs),
      operations: (Array.isArray(qs.operations) ? (qs.operations as Element[]) : [])
        .map((o) => ({ id: o.id, name: name(o), inputModelId: str(o.inputModelId), outputModelId: str(o.outputModelId),
          ...(Array.isArray(o.searchFields) ? { searchFields: o.searchFields as { field: string; weight?: 'HIGH' | 'MEDIUM' | 'LOW' }[] } : {}) })),
    })),
    scheduledTriggers: (members?.scheduledTriggers ?? []).map((t) => ({
      id: t.id,
      name: name(t),
      cronExpression: str(t.cronExpression),
      useCaseId: str(t.useCaseId),
    })),
  };
}

function useCase(uc: Element): UseCaseRef {
  const steps = Array.isArray(uc.steps) ? (uc.steps as Element[]) : [];
  return {
    id: uc.id,
    name: name(uc),
    policy: uc.policy === true,
    ...(uc.aiOperationType ? { aiOperationType: str(uc.aiOperationType) } : {}),
    ...(uc.approvalRoleId ? { approvalRoleId: str(uc.approvalRoleId) } : {}),
    stepIds: steps.map((s) => s.id),
    steps: steps.map((s) => ({
      id: s.id,
      name: str(s.name),
      type: str(s.type),
      customCodeId: str(s.customCodeId),
      // a step's targets: what the canvas draws every call and publish edge from
      aggregateId: str(s.aggregateId),
      operationId: str(s.operationId),
      useCaseId: str(s.useCaseId),
      queryServiceId: str(s.queryServiceId),
      queryOperationId: str(s.queryOperationId),
      domainEventId: str(s.domainEventId),
      applicationEventId: str(s.applicationEventId),
      externalUseCaseId: str(s.externalUseCaseId),
      modelMappingId: str(s.modelMappingId),
      domainServiceId: str(s.domainServiceId),
      as: str(s.as),
      gatewayOperationId: str(s.gatewayOperationId),
      intent: str(s.intent),
    })),
    scenarios: (Array.isArray(uc.scenarios) ? (uc.scenarios as Element[]) : []).map((s) => ({
      id: s.id, name: str(s.name), text: str(s.text), given: facts(s.given), when: values(s.when), then: facts(s.then), result: values(s.result),
      ...(asList(s.requirementIds).length ? { requirementIds: asList(s.requirementIds) } : {}),
    })),
    inputModelId: str(uc.inputModelId),
    outputModelId: str(uc.outputModelId),
    exposedAsRest: uc.exposedAsRest === true, exposedAsUi: uc.exposedAsUi === true,
  };
}

/** Example values: by hand they may be numbers or booleans, here they are always text. */
const values = (v: unknown): Record<string, string> | undefined =>
  (v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).map(([k, x]) => [k, String(x ?? '')])) : undefined);
const facts = (list: unknown): ScenarioFactRef[] | undefined => (Array.isArray(list) ? (list as Element[]).map((f) => {
  const examples = values(f.values);
  return {
    ...(str(f.eventId) ? { eventId: str(f.eventId) } : {}),
    ...(str(f.aggregateId) ? { aggregateId: str(f.aggregateId) } : {}),
    ...(str(f.invariantId) ? { invariantId: str(f.invariantId) } : {}),
    ...(examples ? { values: examples } : {}),
  };
}) : undefined);

const domainEvent = (event: Element): DomainEventRef => ({
  id: event.id, name: name(event), modelId: str(event.modelId),
  topicName: event.publishAsIntegrationEvent === true ? str(event.topicName) : undefined,
});

const integrationEvent = (e: Element): ApplicationEventRef => ({
  id: e.id, name: name(e), sourceDomainEventId: str(e.sourceDomainEventId),
  payloadModelId: str(e.payloadModelId), topicName: str(e.topicName),
});

const aggregate = (agg: Element, owner: OwnerIndex): AggregateRef => ({
  id: agg.id,
  name: name(agg),
  boundedContextId: owner.of.get(agg.id) ?? '',
  modelId: str(agg.modelId),
  ...(Array.isArray(agg.uniqueKeys) && agg.uniqueKeys.length ? { uniqueKeys: agg.uniqueKeys as string[][] } : {}),
  invariants: invariants(agg),
  operations: operations(agg),
});

const operations = (owner: Element): OperationRef[] => (Array.isArray(owner.operations) ? (owner.operations as Element[]) : [])
  .map((o) => ({ id: o.id, name: name(o), intent: str(o.intent), ...(Array.isArray(o.steps) && o.steps.length ? { steps: operationSteps(o.steps) } : {}) }));

const operationSteps = (steps: unknown): OperationStepRef[] => (Array.isArray(steps) ? (steps as Element[]) : []).map((s) => ({
  id: s.id, name: name(s), type: str(s.type), intent: str(s.intent),
  aggregateId: str(s.aggregateId), operationId: str(s.operationId), domainEventId: str(s.domainEventId),
  modelMappingId: str(s.modelMappingId), domainServiceId: str(s.domainServiceId), as: str(s.as),
  fieldName: str(s.fieldName), value: str(s.value), condition: str(s.condition), collection: str(s.collection), itemVar: str(s.itemVar),
  then: operationSteps(s.then), else: operationSteps(s.else), body: operationSteps(s.body),
}));

const invariants = (owner: Element): InvariantRef[] => (Array.isArray(owner.invariants) ? (owner.invariants as Element[]) : []).map((i) => {
  const [first] = (Array.isArray(i.conditions) ? (i.conditions as Element[]) : []);
  return { id: i.id, name: name(i), expression: str(first?.expression), errorMessage: str(first?.errorMessage) };
});

const entity = (ent: Element): EntityRef => ({
  id: ent.id,
  name: name(ent),
  aggregateId: str(ent.parentAggregateId) ?? '',
  modelId: str(ent.modelId),
  invariants: invariants(ent),
});

const valueObject = (vo: Element, owner: OwnerIndex): ValueObjectRef => ({
  id: vo.id,
  name: name(vo),
  aggregateId: owner.voAgg.get(vo.id) ?? '',
  type: str(vo.type),
  invariants: invariants(vo),
});

const REQUIRED = new Set(['NotNull', 'NotEmpty', 'NotBlank']);
function validations(f: Element): Pick<ModelFieldRef, 'required' | 'validations'> {
  const all = Array.isArray(f.validations) ? (f.validations as Element[]) : [], rest = all.filter((v) => v.type !== 'NotNull');
  return { ...(all.some((v) => REQUIRED.has(String(v.type))) ? { required: true } : {}),
    ...(rest.length ? { validations: rest.map((v) => ({ type: String(v.type), ...(str(v.params) ? { params: str(v.params) } : {}) })) } : {}) };
}

/** What a field refers to, when it is not a basic type. */
function fieldRef(f: Element): NonNullable<ModelFieldRef['ref']> | undefined {
  for (const [key, kind] of [['valueObjectId', 'value-object'], ['entityId', 'entity'], ['modelId', 'model'], ['enumId', 'enum']] as const) {
    const id = str(f[key]);
    if (id) return { kind, id };
  }
  return undefined;
}

const named = (element: Element) => ({ id: element.id, name: name(element) });

function nestedNamed(value: unknown): { id: string; name: string }[] {
  return Array.isArray(value)
    ? (value as Element[]).map((item) => ({ id: item.id, name: name(item) }))
    : [];
}

/** The editor identifies a relation by its endpoints; the store keeps an id for the file name. */
function relation(rel: Element): ContextMapRelation {
  return {
    sourceId: str(rel.sourceBoundedContextId) ?? '',
    targetId: str(rel.targetBoundedContextId) ?? '',
    type: (rel.type as ContextMapRelation['type']) ?? null,
    declared: true,
  };
}

const name = (element: Element) => str(element.name) ?? element.id;
const str = (value: unknown) => (typeof value === 'string' && value ? value : undefined);
