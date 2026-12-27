/**
 * What a line traced between two boxes of a view means, for the pairs the classic editor's gesture
 * vocabulary (`connectionOptions`) never covered: the UI with its models and use cases, models with
 * each other, and what is deployed with where it answers. Testable without a DOM.
 */
import type { ModuxCommand } from '../commands.js';
import type { ModelFieldRef, ModuxModel } from '../model.js';
import { catalogEntries, operationSteps } from './catalog.js';
import { t, type MessageKey } from '../i18n/index.js';
import { fireFrom, listFrom, screenFor, showModel } from './page-content.js';
import { flatMenu } from './view-lines.js';

export interface ConnectChoice { id: string; label: string; hint: string; apply(): void }
export interface ConnectEnd { id: string; label: string }

/** What a text search can look in: a value kept as text in its row. */
const isTextField = (f: ModelFieldRef) => !f.ref && !['integer', 'number', 'money', 'date', 'time', 'dateTime', 'bool', 'file', 'array'].includes(f.type ?? 'string');

export function viewConnections(m: ModuxModel, src: ConnectEnd, tgt: ConnectEnd, run: (c: ModuxCommand) => void,
  newId: (prefix: string) => string = (p) => `${p}-${Date.now()}`): ConnectChoice[] {
  const out: ConnectChoice[] = [];
  const contexts = m.boundedContexts, placed = operationSteps(m);
  const sets = {
    model: m.models, enum: m.enums, app: m.uiApps, page: m.pages, mockup: m.mockups, shell: m.uiShells, service: m.services,
    url: m.urls, module: m.modules, contentType: m.contentTypes, contentStore: m.contentStores, group: m.buttonGroups, code: m.customCodes,
    actor: m.actors, system: m.systems,
    // people who are only told about: nobody of them signs in
    person: [...(m.actors ?? []), ...(m.archimateElements ?? []).filter((e) => ['BusinessActor', 'BusinessRole', 'Stakeholder'].includes(e.concept))],
    notification: m.notifications, document: m.documents, transformation: m.transformations, idp: m.identityProviders,
    valueObject: m.valueObjects, entity: m.entities,
    note: m.notes, context: contexts,
    useCase: [...contexts.flatMap((c) => c.useCases ?? []), ...(m.looseUseCases ?? [])],
    query: contexts.flatMap((c) => c.queryServices ?? []),
    event: contexts.flatMap((c) => [...(c.domainEvents ?? []), ...(c.applicationEvents ?? [])]),
    aggregate: m.aggregates, projection: m.projections,
    queryOperation: contexts.flatMap((c) => c.queryServices ?? []).flatMap((q) => q.operations ?? []),
    apiOperation: (m.apis ?? []).flatMap((a) => a.operations),
    agent: m.aiAgents, workflow: m.workflows, step: (m.workflows ?? []).flatMap((w) => w.steps ?? []),
    subscription: m.subscriptions, aggregation: m.eventAggregations, saga: m.sagas,
    integrationEvent: catalogEntries(m).filter((e) => e.renameType === 'integration-event'),
    ucStep: [...contexts.flatMap((c) => c.useCases ?? []), ...(m.looseUseCases ?? [])].flatMap((u) => u.steps ?? []),
    field: (m.models ?? []).flatMap((x) => x.fields ?? []), mapping: m.modelMappings,
    gateway: m.gateways, gatewayOperation: (m.gateways ?? []).flatMap((g) => g.operations ?? []),
    operation: (m.aggregates ?? []).flatMap((a) => a.operations ?? []), opStep: placed.map((x) => x.step), workflowGateway: m.workflowGateways,
    domainService: contexts.flatMap((c) => c.domainServices ?? []), serviceOperation: contexts.flatMap((c) => c.domainServices ?? []).flatMap((d) => d.operations ?? []), external: m.externalSystems, table: (m.externalSystems ?? []).flatMap((x) => x.tables ?? []),
    // whether a context has them yet or not
    domainEvent: catalogEntries(m).filter((e) => e.renameType === 'domain-event'),
    readModel: catalogEntries(m).filter((e) => e.renameType === 'read-model'),
  } as Record<string, { id: string }[] | undefined>;
  const is = (kind: string, id: string) => (sets[kind] ?? []).some((x) => x.id === id);
  /** The pair in either direction: who is `a` and who is `b`, however it was traced. */
  const pair = (a: string, b: string): [ConnectEnd, ConnectEnd] | null =>
    (is(a, src.id) && is(b, tgt.id) ? [src, tgt] : is(a, tgt.id) && is(b, src.id) ? [tgt, src] : null);
  const offer = (id: string, key: MessageKey, a: ConnectEnd, b: ConnectEnd, ...commands: ModuxCommand[]) => {
    const label = t(key, { source: a.label, target: b.label });
    out.push({ id, label, hint: label, apply: () => commands.forEach(run) });
  };
  const directed = (a: string, b: string) => is(a, src.id) && is(b, tgt.id);
  let p: [ConnectEnd, ConnectEnd] | null;

  // A note is about whatever it is tied to, and about nothing else.
  if (is('note', src.id) || is('note', tgt.id)) {
    const [note, about] = is('note', src.id) ? [src, tgt] : [tgt, src];
    offer('note', 'archi.connect.note', note, about, { kind: 'note-attach', id: note.id, targetId: about.id });
    return out;
  }

  // --- the UI -----------------------------------------------------------------------------------
  const entry = (app: ConnectEnd, target: ConnectEnd, aim?: (itemId: string) => ModuxCommand): ModuxCommand[] => {
    const itemId = newId('mi');
    return [{ kind: 'add-menu-item', appId: app.id, itemId, label: target.label, ...(aim ? {} : { pageId: target.id }) }, ...(aim ? [aim(itemId)] : [])];
  };
  if ((p = pair('app', 'page'))) {
    const [app, page] = p;
    offer('menu-page', 'archi.connect.opens', app, page, ...entry(app, page));
    const type = m.uiApps?.find((a) => a.id === app.id)?.type;
    if (!type || type === 'APP') offer('app-home', 'archi.connect.home', app, page, { kind: 'set-app-home-page', appId: app.id, pageId: page.id });
    if (type === 'MASTER_DETAIL') offer('app-header', 'archi.connect.header', app, page, { kind: 'set-app-header-page', appId: app.id, pageId: page.id });
  }
  if (directed('app', 'app') && src.id !== tgt.id)
    offer('menu-app', 'archi.connect.opens', src, tgt, ...entry(src, tgt, (itemId) => ({ kind: 'set-menu-app', appId: src.id, itemId, toAppId: tgt.id })));
  if ((p = pair('app', 'useCase'))) {
    const [app, uc] = p;
    // an entry that already fires it is the one that opens the new page
    const item = flatMenu(m.uiApps?.find((a) => a.id === app.id)?.menuItems).find((x) => x.item.useCaseId === uc.id)?.item.id;
    offer('menu-screen', 'archi.connect.screen', app, uc, ...screenFor(m, uc.id, app.id, item).commands);
    if (!item) offer('menu-use-case', 'archi.connect.fires', app, uc, ...entry(app, uc, (itemId) => ({ kind: 'set-menu-use-case', appId: app.id, itemId, useCaseId: uc.id })));
  }
  // its listing and its forms
  if ((p = pair('app', 'aggregate'))) {
    const [app, agg] = p;
    offer('menu-aggregate', 'archi.connect.manages', app, agg, ...entry(app, agg, (itemId) => ({ kind: 'set-menu-aggregate', appId: app.id, itemId, aggregateId: agg.id }) as ModuxCommand));
  }
  if ((p = pair('page', 'useCase'))) offer('page-button', 'archi.connect.fires', p[0], p[1], ...fireFrom(m, m.pages!.find((x) => x.id === p![0].id)!, p[1].id));
  if ((p = pair('page', 'model'))) offer('page-model', 'archi.connect.shows', p[0], p[1], ...showModel(m.pages!.find((x) => x.id === p![0].id)!, p[1].id));
  if ((p = pair('app', 'model'))) offer('app-model', 'archi.connect.shows', p[0], p[1], { kind: 'set-app-model', appId: p[0].id, modelId: p[1].id });
  if ((p = pair('query', 'page'))) offer('page-listing', 'archi.connect.lists', p[0], p[1], ...listFrom(m, m.pages!.find((x) => x.id === p![1].id)!, p[0].id));
  // one query in particular: in a page, in the menu, behind an operation of an API
  const serviceOf = (operationId: string) => contexts.flatMap((c) => c.queryServices ?? []).find((q) => (q.operations ?? []).some((o) => o.id === operationId))!.id;
  if ((p = pair('queryOperation', 'page')))
    offer('page-listing', 'archi.connect.lists', p[0], p[1], ...listFrom(m, m.pages!.find((x) => x.id === p![1].id)!, serviceOf(p[0].id), p[0].id));
  if ((p = pair('app', 'queryOperation'))) {
    const [app, q] = p;
    offer('menu-query', 'archi.connect.shows', app, q, ...entry(app, q, (itemId) => ({ kind: 'set-menu-query-operation', appId: app.id, itemId, queryServiceId: serviceOf(q.id), queryOperationId: q.id }) as ModuxCommand));
  }
  if ((p = pair('apiOperation', 'queryOperation')))
    offer('api-query', 'archi.connect.answersWith', p[0], p[1], { kind: 'set-api-operation-query', apiId: m.apis!.find((a) => a.operations.some((o) => o.id === p![0].id))!.id, id: p[0].id, queryOperationId: p[1].id });
  // who uses what, seen from outside (a C4 context or container diagram): it is told, nothing is generated
  const uses = (a: ConnectEnd, b: ConnectEnd) => {
    const id = `ar-${a.id}-${b.id}-association`;
    if (!(m.archimateRelations ?? []).some((r) => r.id === id)) offer('uses', 'archi.connect.uses', a, b, { kind: 'add-archimate-relation', id, sourceId: a.id, targetId: b.id, type: 'association', label: t('archi.default.uses') } as ModuxCommand);
  };
  for (const kind of ['system', 'service']) if ((p = pair('person', kind))) uses(p[0], p[1]);
  for (const kind of ['system', 'external']) if (directed('system', kind) || directed(kind, 'system')) { uses(src, tgt); break; }
  if ((p = pair('mockup', 'page'))) offer('mockup-page', 'archi.connect.mockupOf', p[0], p[1], { kind: 'set-mockup-page', id: p[0].id, pageId: p[1].id });
  if ((p = pair('page', 'group'))) offer('page-group', 'archi.connect.shows', p[0], p[1], { kind: 'add-page-bar-group', pageId: p[0].id, id: p[1].id, bar: 'toolbar' } as ModuxCommand);
  if ((p = pair('group', 'useCase'))) {
    const [group, uc] = p;
    const itemId = newId('btn');
    offer('group-button', 'archi.connect.fires', group, uc,
      { kind: 'add-group-button', id: group.id, itemId, label: uc.label } as ModuxCommand,
      { kind: 'set-group-button-target', id: group.id, itemId, useCaseId: uc.id } as ModuxCommand);
  }
  if ((p = pair('shell', 'service'))) offer('shell-service', 'archi.connect.federates', p[0], p[1], { kind: 'add-ui-shell-service', id: p[0].id, targetId: p[1].id });

  // --- data -------------------------------------------------------------------------------------
  if ((p = pair('useCase', 'model'))) {
    offer('uc-input', 'archi.connect.input', p[0], p[1], { kind: 'set-use-case-contract', id: p[0].id, inputModelId: p[1].id });
    offer('uc-output', 'archi.connect.output', p[0], p[1], { kind: 'set-use-case-contract', id: p[0].id, outputModelId: p[1].id });
  }
  const set = (type: string, id: string, field: string, value: string): ModuxCommand => ({ kind: 'set-element-field', type, id, path: [field], value });
  if ((p = pair('domainEvent', 'model'))) offer('event-model', 'archi.connect.carries', p[0], p[1], set('domainEvents', p[0].id, 'modelId', p[1].id));
  // what leaves the context, and who listens to it
  if ((p = pair('domainEvent', 'integrationEvent'))) offer('publish-as', 'archi.connect.publishedAs', p[0], p[1], set('integrationEvents', p[1].id, 'sourceDomainEventId', p[0].id));
  if ((p = pair('integrationEvent', 'model'))) offer('event-model', 'archi.connect.carries', p[0], p[1], set('integrationEvents', p[0].id, 'payloadModelId', p[1].id));
  for (const kind of ['integrationEvent', 'domainEvent']) if ((p = pair(kind, 'subscription')))
    offer('subscribe', 'archi.connect.listens', p[1], p[0], { kind: 'set-subscription-event', id: p[1].id, eventId: p[0].id });
  for (const kind of ['useCase', 'saga', 'projection']) if ((p = pair('subscription', kind)))
    offer('subscription-action', 'archi.connect.fires', p[0], p[1], { kind: 'add-subscription-action', id: p[0].id, targetId: p[1].id });
  if ((p = pair('subscription', 'aggregate')))
    offer('subscription-copy', 'archi.connect.keepsCopy', p[0], p[1], { kind: 'add-subscription-action', id: p[0].id, targetId: p[1].id });
  if ((p = pair('subscription', 'table'))) offer('subscribe-table', 'archi.connect.listensTable', p[0], p[1], { kind: 'set-subscription-table', id: p[0].id, tableId: p[1].id });
  if ((p = pair('subscription', 'model'))) offer('subscription-model', 'archi.connect.shapedBy', p[0], p[1], set('subscriptions', p[0].id, 'inputModelId', p[1].id));
  // several changes, or events, that are one for the business
  if ((p = pair('aggregation', 'table'))) for (const many of [false, true])
    offer(many ? 'join-many' : 'join-one', many ? 'archi.connect.joinsMany' : 'archi.connect.joinsOne', p[0], p[1], { kind: 'add-aggregation-source', id: p[0].id, targetId: p[1].id, many });
  for (const kind of ['domainEvent', 'integrationEvent']) if (directed(kind, 'aggregation')) for (const many of [false, true])
    offer(many ? 'join-many' : 'join-one', many ? 'archi.connect.joinsMany' : 'archi.connect.joinsOne', tgt, src, { kind: 'add-aggregation-source', id: tgt.id, targetId: src.id, many });
  if (directed('aggregation', 'integrationEvent')) {
    offer('aggregation-complete', 'archi.connect.publishesComplete', src, tgt, set('eventAggregations', src.id, 'integrationEventId', tgt.id));
    offer('aggregation-changed', 'archi.connect.publishesChanged', src, tgt, set('eventAggregations', src.id, 'changedEventId', tgt.id));
  }
  if ((p = pair('table', 'model'))) {
    const system = m.externalSystems!.find((x) => (x.tables ?? []).some((x2) => x2.id === p![0].id))!.id;
    offer('table-model', 'archi.connect.shapedBy', p[0], p[1], { kind: 'set-element-field', type: 'externalSystems', id: system, path: ['tables', p[0].id, 'modelId'], value: p[1].id });
  }
  // how what arrives turns into what is known here
  if ((p = pair('projection', 'mapping'))) offer('projection-mapping', 'archi.connect.applies', p[0], p[1], set('projections', p[0].id, 'modelMappingId', p[1].id));
  /** The one of them the mapping starts from the shape of; without any, each of them. */
  const arrivals = <T extends { shape?: string }>(mappingId: string, all: T[]): T[] => {
    const from = m.modelMappings?.find((x) => x.id === mappingId)?.sourceModelId;
    const same = all.filter((x) => from && x.shape === from);
    return same.length ? same : all;
  };
  const shapeOf = (id?: string) => (m.externalSystems ?? []).flatMap((x) => x.tables ?? []).find((x) => x.id === id)?.modelId
    ?? contexts.flatMap((c) => c.integrationEvents ?? []).find((e) => e.id === id)?.payloadModelId ?? contexts.flatMap((c) => c.domainEvents ?? []).find((e) => e.id === id)?.modelId;
  const appliedIn = (a: ConnectEnd, b: ConnectEnd, type: string, list: string, all: { id: string; name: string; shape?: string }[]) => {
    const some = arrivals(b.id, all);
    for (const x of some) offer(`applies-${x.id}`, 'archi.connect.applies', some.length > 1 ? { ...a, label: `${a.label} (${x.name})` } : a, b,
      { kind: 'set-element-field', type, id: a.id, path: [list, x.id, 'modelMappingId'], value: b.id });
  };
  if ((p = pair('aggregation', 'mapping')))
    appliedIn(p[0], p[1], 'eventAggregations', 'sources', (m.eventAggregations!.find((x) => x.id === p![0].id)!.sources ?? []).map((x) => ({ ...x, shape: shapeOf(x.externalTableId ?? x.eventId) })));
  if ((p = pair('subscription', 'mapping')))
    appliedIn(p[0], p[1], 'subscriptions', 'actions', (m.subscriptions!.find((x) => x.id === p![0].id)!.actions ?? []).filter((a) => a.id).map((a) => ({ id: a.id!, name: a.name ?? a.id! })));
  if ((p = pair('readModel', 'model'))) offer('read-model-model', 'archi.connect.shapedBy', p[0], p[1], set('readModels', p[0].id, 'modelId', p[1].id));
  // a query is asked with a model, and its rows have the shape of what it reads
  const ofQuery = (q: string, field: string, value: string): ModuxCommand => ({ kind: 'set-element-field', type: 'queryServices', id: serviceOf(q), path: ['operations', q, field], value });
  if ((p = pair('queryOperation', 'model'))) {
    offer('query-output', 'archi.connect.output', p[0], p[1], ofQuery(p[0].id, 'outputModelId', p[1].id));
    offer('query-input', 'archi.connect.input', p[0], p[1], ofQuery(p[0].id, 'inputModelId', p[1].id));
  }
  if ((p = pair('queryOperation', 'field'))) {
    const query = contexts.flatMap((c) => c.queryServices ?? []).flatMap((q) => q.operations ?? []).find((o) => o.id === p![0].id)!;
    const field = m.models?.find((x) => x.id === query.outputModelId)?.fields?.find((f) => f.id === p![1].id);
    if (field && isTextField(field)) offer('search-in', 'archi.connect.searchesIn', p[0], p[1],
      { kind: 'set-query-search-field', queryServiceId: serviceOf(p[0].id), id: p[0].id, field: field.name, on: true });
  }
  for (const kind of ['readModel', 'aggregate']) if ((p = pair('queryOperation', kind))) {
    const from = [...contexts.flatMap((c) => c.readModels ?? []), ...(m.aggregates ?? [])].find((x) => x.id === p![1].id);
    if (from?.modelId) offer('query-reads', 'archi.connect.reads', p[0], p[1], ofQuery(p[0].id, 'outputModelId', from.modelId));
  }
  // a projection reads events or the state of an aggregate, and writes a read model
  if ((p = pair('projection', 'readModel'))) offer('projection-writes', 'archi.connect.writes', p[0], p[1], set('projections', p[0].id, 'readModelId', p[1].id));
  if ((p = pair('projection', 'table'))) offer('projection-table', 'archi.connect.reads', p[0], p[1], set('projections', p[0].id, 'sourceExternalTableId', p[1].id));
  if ((p = pair('projection', 'aggregate'))) offer('projection-reads', 'archi.connect.reads', p[0], p[1], set('projections', p[0].id, 'sourceAggregateId', p[1].id));
  if ((p = pair('domainEvent', 'projection'))) offer('projection-event', 'archi.connect.updates', p[0], p[1], { kind: 'add-projection-event', id: p[1].id, eventId: p[0].id });
  const field = (type: string) => {
    const fieldId = newId('f');
    const name = tgt.label.charAt(0).toLowerCase() + tgt.label.slice(1).replace(/\s+/g, '');
    offer(`field-${type}`, 'archi.connect.field', src, tgt,
      { kind: 'add-model-field', modelId: src.id, fieldId, name, type: 'string' } as ModuxCommand,
      { kind: 'set-model-field-type', modelId: src.id, fieldId, type, targetId: tgt.id });
  };
  if (directed('model', 'model') && src.id !== tgt.id) {
    field('model');
    offer('mapping', 'archi.connect.maps', src, tgt, { kind: 'add-model-mapping', id: newId('mapping'), name: `${src.label}To${tgt.label}`, sourceId: src.id, targetId: tgt.id });
  }
  if (directed('model', 'enum')) field('enum');
  if (directed('model', 'valueObject')) field('value-object');
  if (directed('model', 'entity')) field('entity');
  // of what type a field is
  for (const [kind, type] of [['model', 'model'], ['enum', 'enum'], ['valueObject', 'value-object'], ['entity', 'entity']]) if (directed('field', kind)) {
    const owner = m.models!.find((x) => (x.fields ?? []).some((f) => f.id === src.id))!.id;
    if (owner !== tgt.id) offer('field-type', 'archi.connect.isOfType', src, tgt, { kind: 'set-model-field-type', modelId: owner, fieldId: src.id, type, targetId: tgt.id });
  }
  if (directed('model', 'transformation')) offer('tr-in', 'archi.connect.input', tgt, src, { kind: 'add-transformation-input', id: tgt.id, modelId: src.id } as ModuxCommand);
  if (directed('transformation', 'model')) offer('tr-out', 'archi.connect.output', src, tgt, { kind: 'set-transformation-output', id: src.id, modelId: tgt.id });
  if ((p = pair('document', 'model'))) offer('doc-model', 'archi.connect.uses', p[0], p[1], { kind: 'set-document-model', id: p[0].id, modelId: p[1].id });
  if ((p = pair('contentType', 'contentStore'))) offer('content-store', 'archi.connect.keptIn', p[0], p[1], { kind: 'set-content-type-store', id: p[0].id, contentStoreId: p[1].id });

  // --- integration: what is called outside, and how each side's words turn into the other's -------
  const useCaseOf = (stepId: string) => [...contexts.flatMap((c) => c.useCases ?? []), ...(m.looseUseCases ?? [])].find((u) => (u.steps ?? []).some((s) => s.id === stepId))!.id;
  const stepDoes = (step: ConnectEnd, target: ConnectEnd, key: MessageKey, id = 'step-target', reads?: boolean) =>
    offer(id, key, step, target, { kind: 'set-use-case-step-target', useCaseId: useCaseOf(step.id), id: step.id, targetId: target.id, ...(reads ? { reads } : {}) });
  for (const kind of ['useCase', 'operation', 'gatewayOperation', 'queryOperation', 'domainService', 'serviceOperation']) if ((p = pair('ucStep', kind))) stepDoes(p[0], p[1], 'archi.connect.callsIt');
  if ((p = pair('ucStep', 'event'))) stepDoes(p[0], p[1], 'archi.connect.publishes');
  if ((p = pair('ucStep', 'mapping'))) stepDoes(p[0], p[1], 'archi.connect.applies');
  if ((p = pair('ucStep', 'aggregate'))) {
    stepDoes(p[0], p[1], 'archi.connect.saves');
    stepDoes(p[0], p[1], 'archi.connect.reads', 'step-reads', true);
  }
  if (directed('ucStep', 'ucStep') && src.id !== tgt.id && useCaseOf(src.id) === useCaseOf(tgt.id))
    offer('step-order', 'archi.connect.then', src, tgt, { kind: 'order-use-case-step', useCaseId: useCaseOf(src.id), id: tgt.id, afterId: src.id });
  // what an operation does: an aggregate only touches what is its own, a domain service has no state
  const opStep = (step: ConnectEnd, target: ConnectEnd, key: MessageKey, id = 'step-target', reads?: boolean) =>
    offer(id, key, step, target, { kind: 'set-operation-step-target', id: step.id, targetId: target.id, ...(reads ? { reads } : {}) });
  const stepAt = (id: string) => placed.find((x) => x.step.id === id)!;
  if ((p = pair('opStep', 'domainEvent'))) opStep(p[0], p[1], 'archi.connect.publishes');
  if ((p = pair('opStep', 'operation')) && stepAt(p[0].id).operation.id !== p[1].id) opStep(p[0], p[1], 'archi.connect.callsIt');
  if ((p = pair('opStep', 'field'))) {
    const at = stepAt(p[0].id), model = m.models?.find((x) => x.fields?.some((f) => f.id === p![1].id))?.id;
    if (model && (model === at.modelId || at.items.some((i) => i.modelId === model))) opStep(p[0], p[1], 'archi.connect.sets');
  }
  if ((p = pair('opStep', 'mapping')) && !stepAt(p[0].id).aggregate) opStep(p[0], p[1], 'archi.connect.applies');
  for (const kind of ['domainService', 'serviceOperation'])
    if ((p = pair('opStep', kind)) && !stepAt(p[0].id).aggregate && stepAt(p[0].id).operation.id !== p[1].id) opStep(p[0], p[1], 'archi.connect.callsIt');
  if ((p = pair('opStep', 'aggregate')) && !stepAt(p[0].id).aggregate) {
    opStep(p[0], p[1], 'archi.connect.saves');
    opStep(p[0], p[1], 'archi.connect.reads', 'step-reads', true);
  }
  if (directed('opStep', 'opStep') && src.id !== tgt.id && stepAt(src.id).ownerId === stepAt(tgt.id).ownerId && stepAt(src.id).branch === stepAt(tgt.id).branch)
    offer('step-order', 'archi.connect.then', src, tgt, { kind: 'order-operation-step', id: tgt.id, afterId: src.id });
  if (directed('field', 'field') && src.id !== tgt.id) offer('map-field', 'archi.connect.maps', src, tgt, { kind: 'map-field', sourceId: src.id, targetId: tgt.id, mappingId: newId('mapping') });
  if (directed('model', 'mapping')) offer('mapping-from', 'archi.connect.input', tgt, src, set('modelMappings', tgt.id, 'sourceModelId', src.id));
  if (directed('mapping', 'model')) offer('mapping-to', 'archi.connect.output', src, tgt, set('modelMappings', src.id, 'targetModelId', tgt.id));
  if ((p = pair('gatewayOperation', 'model'))) {
    const gateway = m.gateways!.find((g) => (g.operations ?? []).some((o) => o.id === p![0].id))!.id;
    for (const [id, key, field] of [['gw-input', 'archi.connect.input', 'inputModelId'], ['gw-output', 'archi.connect.output', 'outputModelId']] as const)
      offer(id, key, p[0], p[1], { kind: 'set-element-field', type: 'gateways', id: gateway, path: ['operations', p[0].id, field], value: p[1].id });
  }
  if ((p = pair('external', 'gateway'))) offer('external-gateway', 'archi.connect.reachedBy', p[0], p[1], set('externalSystems', p[0].id, 'gatewayId', p[1].id));
  if ((p = pair('service', 'gateway'))) offer('service-gateway', 'archi.connect.deploys', p[0], p[1], { kind: 'add-reference', type: 'services', id: p[0].id, field: 'gatewayIds', value: p[1].id });

  // --- processes: who does each step, and in which order ----------------------------------------
  if ((p = pair('event', 'workflow'))) {
    const [event, workflow] = p;
    // who announces it: the one that is known to, or the only one there is where the event lives
    const context = contexts.find((c) => [...(c.domainEvents ?? []), ...(c.applicationEvents ?? [])].some((e) => e.id === event.id));
    const own = (m.aggregates ?? []).filter((a) => a.boundedContextId === context?.id);
    const known = [...(m.emissions ?? []), ...(m.useCaseEmissions ?? [])].filter((e) => e.domainEventId === event.id).map((e) => e.sourceId);
    const aggregate = own.find((a) => known.includes(a.id)) ?? (own.length === 1 ? own[0] : undefined);
    const useCase = aggregate ? undefined : (context?.useCases ?? []).find((u) => known.includes(u.id));
    offer('workflow-event', 'archi.connect.starts', event, workflow, { kind: 'set-workflow-trigger', id: workflow.id,
      triggerEvent: [...(context?.domainEvents ?? []), ...(context?.applicationEvents ?? [])].find((e) => e.id === event.id)?.name ?? event.label,
      triggerAggregateId: aggregate?.id, triggerUseCaseId: useCase?.id } as ModuxCommand);
  }
  if ((p = pair('integrationEvent', 'workflow')))
    offer('workflow-event', 'archi.connect.starts', p[0], p[1], { kind: 'set-workflow-trigger', id: p[1].id, triggerEvent: contexts.flatMap((c) => c.integrationEvents ?? []).find((e) => e.id === p![0].id)?.name ?? p[0].label } as ModuxCommand);
  const ofStep = (stepId: string, field: string, value: string): ModuxCommand =>
    ({ kind: 'set-element-field', type: 'workflows', id: m.workflows!.find((w) => (w.steps ?? []).some((s) => s.id === stepId))!.id, path: ['steps', stepId, field], value });
  if (directed('step', 'step') && src.id !== tgt.id) {
    const workflow = m.workflows!.find((w) => [src.id, tgt.id].every((id) => (w.steps ?? []).some((s) => s.id === id)));
    if (workflow) offer('step-order', 'archi.connect.then', src, tgt, { kind: 'add-workflow-dependency', workflowId: workflow.id, id: tgt.id, dependsOnStepId: src.id });
  }
  if (src.id !== tgt.id && (directed('step', 'workflowGateway') || directed('workflowGateway', 'step') || directed('workflowGateway', 'workflowGateway') || directed('workflowGateway', 'workflow')))
    offer('step-order', 'archi.connect.then', src, tgt, { kind: 'add-workflow-link', sourceId: src.id, targetId: tgt.id });
  if ((p = pair('step', 'useCase'))) {
    offer('step-use-case', 'archi.connect.doneBy', p[0], p[1], ofStep(p[0].id, 'targetUseCaseId', p[1].id));
    offer('step-undo', 'archi.connect.undoneBy', p[0], p[1], ofStep(p[0].id, 'compensationUseCaseId', p[1].id));
  }
  if ((p = pair('step', 'agent'))) offer('step-agent', 'archi.connect.doneBy', p[0], p[1], ofStep(p[0].id, 'agentId', p[1].id));
  if ((p = pair('step', 'actor'))) offer('step-role', 'archi.connect.doneBy', p[0], p[1], ofStep(p[0].id, 'roleId', p[1].id));
  if ((p = pair('step', 'page'))) offer('step-form', 'archi.connect.shows', p[0], p[1], ofStep(p[0].id, 'formPageId', p[1].id));
  if ((p = pair('agent', 'model'))) offer('agent-output', 'archi.connect.answersWith', p[0], p[1], { kind: 'set-element-field', type: 'aiAgents', id: p[0].id, path: ['outputModelId'], value: p[1].id });

  // --- who is told, who signs in ----------------------------------------------------------------
  if ((p = pair('event', 'notification'))) offer('notification-event', 'archi.connect.triggers', p[0], p[1], { kind: 'set-notification-event', id: p[1].id, targetId: p[0].id });
  if ((p = pair('notification', 'actor'))) offer('notification-actor', 'archi.connect.notifies', p[0], p[1], { kind: 'add-notification-recipient', id: p[0].id, roleId: p[1].id });
  if ((p = pair('actor', 'useCase'))) {
    const [actor, command] = p;
    const uc = [...contexts.flatMap(c => c.useCases ?? []), ...(m.looseUseCases ?? [])].find(u => u.id === command.id);
    if (uc?.aiOperationType === 'COMMAND' && !uc.approvalRoleId && m.actors?.some(a => a.id === actor.id && !a.anonymous)) {
      offer('second-approval', 'archi.connect.approves', actor, command,
        { kind: 'set-use-case-contract', id: command.id, approvalRoleId: actor.id });
    }
  }
  for (const kind of ['useCase', 'query']) if ((p = pair('actor', kind))) offer('actor-use', 'archi.connect.uses', p[0], p[1], { kind: 'add-actor-use', sourceId: p[0].id, targetId: p[1].id });
  if ((p = pair('idp', 'app'))) offer('app-idp', 'archi.connect.signsIn', p[0], p[1], { kind: 'set-identity-provider', id: p[1].id, targetId: p[0].id } as ModuxCommand);

  // --- where it runs and where it answers -------------------------------------------------------
  if ((p = pair('service', 'url'))) offer('service-url', 'archi.connect.answersAt', p[0], p[1], { kind: 'add-service-url', serviceId: p[0].id, id: p[1].id });
  if ((p = pair('service', 'module'))) offer('service-module', 'archi.connect.deploys', p[0], p[1], { kind: 'add-service-module', id: p[0].id, targetId: p[1].id } as unknown as ModuxCommand);
  if (is('code', src.id) && src.id !== tgt.id) offer('code-uses', 'archi.connect.uses', src, tgt, { kind: 'add-custom-code-use', id: src.id, elementId: tgt.id });
  return out;
}
