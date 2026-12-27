/**
 * Every relation the model holds between two elements, as a line a view can draw, together with
 * what deletes it. The store keeps these inside one of the two ends (a step that calls, a list of
 * ids); a view needs the pair. One table, so a relation is never drawable but not erasable, or the
 * other way round, without it being written down here.
 *
 * Directions follow ArchiMate where it has an opinion: what serves points at who it serves, so an
 * agent that uses an API is drawn from the API to the agent.
 */
import { infrastructure } from './infrastructure.js';
import type { ModuxCommand } from '../commands.js';
import type { ModuxModel, UiMenuEntryRef } from '../model.js';
import { language, t } from '../i18n/index.js';
import { flatContent, setNode, stopFiring } from './page-content.js';
import { fieldSetBy, operationSteps } from './catalog.js';

export interface ModelLine {
  id: string;
  sourceId: string;
  targetId: string;
  /** The ArchiMate relation it is drawn as. */
  kind: string;
  label?: string;
  /** Which way the data goes in an access: a write (default), or a read. */
  reads?: boolean;
  /** The commands that take the relation out of the model. None: it is part of something edited elsewhere. */
  remove?: ModuxCommand[];
}

/** The host of a web address: what a domain is compared with. */
export function hostOf(url?: string): string {
  return (url ?? '').trim().replace(/^[a-z][a-z0-9+.-]*:\/\//i, '').split(/[/:?#]/)[0].toLowerCase();
}

/** The declared domain an address belongs to: the longest one it ends in. */
export function domainOf(m: ModuxModel, url?: string): string | undefined {
  const host = hostOf(url);
  if (!host) return undefined;
  return [...(m.domains ?? [])]
    .filter((d) => host === d.name.toLowerCase() || host.endsWith(`.${d.name.toLowerCase()}`))
    .sort((a, b) => b.name.length - a.name.length)[0]?.id;
}

export const flatMenu = (items: UiMenuEntryRef[] = [], depth = 0): { item: UiMenuEntryRef; depth: number }[] =>
  items.flatMap((item) => [{ item, depth }, ...flatMenu(item.children, depth + 1)]);

const cache = new WeakMap<ModuxModel, { language: string; lines: ModelLine[] }>();
export function modelLines(m: ModuxModel): ModelLine[] {
  const cached = cache.get(m);
  if (cached?.language === language()) return cached.lines;
  const byId = new Map<string, ModelLine>();
  /** One line per pair and meaning: a second one adds its name and what deletes it too. */
  const line = (prefix: string, sourceId: string | undefined | null, targetId: string | undefined | null, kind: string,
    extra: { label?: string; reads?: boolean; remove?: ModuxCommand | ModuxCommand[] } = {}) => {
    if (!sourceId || !targetId || sourceId === targetId) return;
    const id = `${prefix}:${sourceId}->${targetId}`;
    const remove = extra.remove === undefined ? undefined : Array.isArray(extra.remove) ? extra.remove : [extra.remove];
    const old = byId.get(id);
    if (!old) { byId.set(id, { id, sourceId, targetId, kind, label: extra.label || undefined, reads: extra.reads, remove }); return; }
    if (extra.label && !(old.label ?? '').split(', ').includes(extra.label)) old.label = old.label ? `${old.label}, ${extra.label}` : extra.label;
    // a line that one of its reasons cannot delete is not deleted halfway
    if (!old.remove || !remove) old.remove = undefined;
    else for (const c of remove) if (!old.remove.some((o) => JSON.stringify(o) === JSON.stringify(c))) old.remove.push(c);
  };

  // --- events: who announces them, who reacts ---------------------------------------------------
  for (const e of [...(m.emissions ?? []), ...(m.useCaseEmissions ?? [])])
    line('emits', e.sourceId, e.domainEventId, 'triggering', { label: t('archi.edge.emits'), remove: { kind: 'remove-emission', sourceId: e.sourceId, targetId: e.domainEventId } });
  const { eventByName, domainEvents, integrationEvents, links } = infrastructure(m);
  for (const link of links) line(link.prefix, link.sourceId, link.targetId, link.kind);
  for (const f of m.flows ?? []) {
    const remove: ModuxCommand = { kind: 'remove-flow', id: f.id };
    line('flow', f.sourceId, f.targetId, 'flow', { label: f.triggerEvent || f.name, remove });
    const event = f.triggerEvent ? eventByName.get(f.triggerEvent) : undefined;
    line('reacts', event, f.targetUseCaseId, 'triggering', { remove });
  }
  for (const s of m.subscriptions ?? []) {
    line('subscribes', s.eventName ? eventByName.get(s.eventName) : undefined, s.id, 'triggering', { remove: { kind: 'set-element-field', type: 'subscriptions', id: s.id, path: ['eventName'], value: undefined } });
    const clearSub = (path: string[]): ModuxCommand => ({ kind: 'set-element-field', type: 'subscriptions', id: s.id, path, value: undefined });
    line('sub-table', s.externalTableId, s.id, 'triggering', { label: t('archi.edge.captures'), remove: clearSub(['externalTableId']) });
    line('sub-model', s.id, s.inputModelId, 'access', { reads: true, remove: clearSub(['inputModelId']) });
    for (const a of s.actions ?? []) {
      line('sub-action', s.id, a.useCaseId ?? a.sagaId ?? a.projectionId ?? a.aggregateId, 'triggering', a.id ? { remove: { kind: 'remove-piece', type: 'subscriptions', id: s.id, list: 'actions', pieceId: a.id }, ...(a.aggregateId ? { label: t('archi.edge.keepsCopy') } : {}) } : {});
      line('sub-applies', a.modelMappingId, s.id, 'serving', a.id ? { remove: clearSub(['actions', a.id, 'modelMappingId']) } : {});
    }
  }
  // several changes that are one: what it joins, and what it publishes when it is complete
  for (const a of m.eventAggregations ?? []) {
    const clearAgg = (path: string[]): ModuxCommand => ({ kind: 'set-element-field', type: 'eventAggregations', id: a.id, path, value: undefined });
    for (const x of a.sources ?? []) {
      line('joins', x.externalTableId ?? x.eventId, a.id, 'flow', { label: x.many ? `${x.name} *` : x.name, remove: { kind: 'remove-piece', type: 'eventAggregations', id: a.id, list: 'sources', pieceId: x.id } });
      line('agg-applies', x.modelMappingId, a.id, 'serving', { label: x.name, remove: clearAgg(['sources', x.id, 'modelMappingId']) });
    }
    line('agg-publishes', a.id, a.integrationEventId, 'triggering', { label: t('archi.edge.complete'), remove: clearAgg(['integrationEventId']) });
    line('agg-publishes', a.id, a.changedEventId, 'triggering', { label: t('archi.edge.changed'), remove: clearAgg(['changedEventId']) });
  }
  for (const x of m.externalSystems ?? []) for (const table of x.tables ?? [])
    line('table-model', table.id, table.modelId, 'association', { label: t('archi.edge.row'), remove: { kind: 'set-element-field', type: 'externalSystems', id: x.id, path: ['tables', table.id, 'modelId'], value: undefined } });
  for (const p of m.projections ?? []) {
    line('proj-applies', p.modelMappingId, p.id, 'serving', { remove: { kind: 'set-element-field', type: 'projections', id: p.id, path: ['modelMappingId'], value: undefined } });
    for (const id of p.handledEventIds ?? []) line('proj-event', id, p.id, 'triggering');
    line('proj-agg', p.id, p.sourceAggregateId, 'access', { reads: true });
    const table = (m.externalSystems ?? []).flatMap((x) => x.tables ?? []).find((x) => x.id === p.sourceExternalTableId);
    line('proj-table', p.id, p.sourceExternalTableId, 'access', { reads: true, label: t(table?.changeCapture ? 'archi.edge.captures' : 'archi.edge.readsWhole'),
      remove: { kind: 'set-element-field', type: 'projections', id: p.id, path: ['sourceExternalTableId'], value: undefined } });
  }

  // --- what a use case does ---------------------------------------------------------------------
  for (const c of m.useCaseCalls ?? [])
    line('uc-call', c.sourceId, c.targetId, 'triggering', { label: t('archi.edge.calls'), remove: { kind: 'remove-use-case-call', sourceId: c.sourceId, targetId: c.targetId } });
  for (const c of m.queryCalls ?? [])
    line('qs-call', c.targetId, c.sourceId, 'serving', { remove: { kind: 'remove-query-call', sourceId: c.sourceId, targetId: c.targetId } });
  for (const c of m.aggregateCalls ?? [])
    line('agg-call', c.sourceId, c.targetId, 'access', { remove: { kind: 'remove-aggregate-call', sourceId: c.sourceId, targetId: c.targetId } });
  for (const c of m.externalUseCaseCalls ?? [])
    line('ext-uc-call', c.targetId, c.sourceId, 'serving', { remove: { kind: 'remove-external-uc-call', sourceId: c.sourceId, targetId: c.targetId } });
  for (const bc of m.boundedContexts) for (const s of bc.scheduledTriggers ?? [])
    line('fires', s.id, s.useCaseId, 'triggering', { remove: { kind: 'set-scheduled-trigger-target', id: s.id, targetUseCaseId: null } });

  for (const u of [...m.boundedContexts.flatMap((bc) => bc.useCases ?? []), ...(m.looseUseCases ?? [])]) for (const s of u.steps ?? []) {
    const remove: ModuxCommand = { kind: 'set-use-case-step-target', useCaseId: u.id, id: s.id, targetId: null };
    line('step-does', s.id, s.useCaseId ?? s.domainEventId ?? s.applicationEventId, 'triggering', { remove });
    line('step-does', s.id, s.operationId ?? s.aggregateId, 'access', { reads: s.type === 'ReadAggregate', remove });
    line('step-does', s.queryOperationId ?? s.queryServiceId, s.id, 'serving', { remove });
    if (!s.operationId) line('step-does', s.domainServiceId, s.id, 'serving', { remove });
    line('step-uses', s.gatewayOperationId, s.id, 'serving', { remove });
    line('step-uses', s.modelMappingId, s.id, 'serving', { remove });
  }
  for (const placed of operationSteps(m)) {
    const s = placed.step;
    const remove: ModuxCommand = { kind: 'set-operation-step-target', id: s.id, targetId: null };
    line('step-does', s.id, s.domainEventId, 'triggering', { remove });
    line('step-does', s.id, s.operationId ?? s.aggregateId, 'access', { reads: s.type === 'ReadAggregate', remove });
    if (!s.operationId) line('step-does', s.domainServiceId, s.id, 'serving', { remove });
    line('step-uses', s.modelMappingId, s.id, 'serving', { remove });
    if (s.type === 'SetField') line('step-sets', s.id, fieldSetBy(m, placed)?.id, 'access', { label: t('archi.edge.sets'), remove });
  }
  for (const g of m.gateways ?? []) for (const o of g.operations ?? []) {
    const clearOp = (field: string): ModuxCommand => ({ kind: 'set-element-field', type: 'gateways', id: g.id, path: ['operations', o.id, field], value: undefined });
    line('gw-in', o.id, o.inputModelId, 'access', { reads: true, label: t('archi.edge.input'), remove: clearOp('inputModelId') });
    line('gw-out', o.id, o.outputModelId, 'access', { label: t('archi.edge.output'), remove: clearOp('outputModelId') });
  }
  for (const x of m.externalSystems ?? []) line('reached-by', x.id, x.gatewayId, 'serving', { remove: { kind: 'set-element-field', type: 'externalSystems', id: x.id, path: ['gatewayId'], value: undefined } });
  // a mapping, and what each of its rules does
  for (const mm of m.modelMappings ?? []) {
    const clearEnd = (field: string): ModuxCommand => ({ kind: 'set-element-field', type: 'modelMappings', id: mm.id, path: [field], value: undefined });
    line('maps-from', mm.sourceModelId, mm.id, 'flow', { remove: clearEnd('sourceModelId') });
    line('maps-to', mm.id, mm.targetModelId, 'flow', { remove: clearEnd('targetModelId') });
    for (const r of mm.rules ?? []) line('maps-field', r.sourceFieldId, r.targetFieldId, 'flow', {
      label: [r.transform, r.argument].filter(Boolean).join(' ') || undefined,
      remove: { kind: 'set-mapping-field', id: mm.id, targetId: r.targetFieldId!, sourceId: null, transform: null } as unknown as ModuxCommand,
    });
  }

  // --- people and other systems -----------------------------------------------------------------
  // Clearing an approval requirement is explicit in the inspector, never implicit in erasing a line.
  for (const uc of [...m.boundedContexts.flatMap(c => c.useCases ?? []), ...(m.looseUseCases ?? [])])
    line('second-approval', uc.approvalRoleId, uc.id, 'assignment', { label: t('archi.edge.approves') });
  for (const u of m.actorUses ?? [])
    line('actor-use', u.targetId, u.actorId, 'serving', { remove: { kind: 'remove-actor-use', sourceId: u.actorId, targetId: u.targetId } });
  for (const d of m.actorExternalDependencies ?? [])
    line('actor-ext', d.externalSystemId, d.actorId, 'serving', { remove: { kind: 'remove-actor-external', sourceId: d.actorId, targetId: d.externalSystemId } });
  for (const d of m.externalSystemDependencies ?? [])
    line('ext-dep', d.targetId, d.sourceId, 'serving', { label: d.type === 'CQRS' ? 'CQRS' : undefined, remove: { kind: 'remove-external-dependency', sourceId: d.sourceId, targetId: d.targetId } });
  for (const c of m.externalCalls ?? [])
    line('ext-call', c.externalSystemId, c.useCaseId, 'triggering', { label: t('archi.edge.calls'), remove: { kind: 'remove-external-call', sourceId: c.externalSystemId, targetId: c.useCaseId } });

  // --- APIs -------------------------------------------------------------------------------------
  for (const a of m.apis ?? []) {
    line('published', a.publishedByExternalSystemId, a.id, 'composition');
    for (const o of a.operations ?? []) {
      line('op-impl', o.targetUseCaseId, o.id, 'realization', { remove: { kind: 'set-api-operation-target', apiId: a.id, id: o.id } });
      line('op-query', o.targetQueryOperationId ?? o.targetQueryServiceId, o.id, 'realization', { remove: { kind: 'set-api-operation-query', apiId: a.id, id: o.id, queryOperationId: null } });
      if (!o.targetUseCaseId) line('op-ctx', o.targetBoundedContextId, o.id, 'realization', { remove: { kind: 'set-api-operation-target', apiId: a.id, id: o.id } });
    }
  }
  for (const i of m.apiImplementations ?? [])
    line('api-impl', i.boundedContextId, i.apiId, 'realization', { remove: { kind: 'remove-api-implementation', apiId: i.apiId, boundedContextId: i.boundedContextId } });
  for (const i of m.apiOperationImplementations ?? []) line('op-site', i.useCaseId, i.operationId, 'realization');
  for (const p of m.proxyApis ?? []) {
    line('proxies', p.targetApiId, p.id, 'serving', { remove: { kind: 'set-proxy-target', id: p.id, targetId: null } as unknown as ModuxCommand });
    line('published', p.publishedByExternalSystemId, p.id, 'composition');
  }

  // --- agents -----------------------------------------------------------------------------------
  const serves = (prefix: string, agentId: string, id: string, kind: string) =>
    line(prefix, id, agentId, 'serving', { remove: { kind, sourceId: agentId, targetId: id } as ModuxCommand });
  for (const u of m.agentUses ?? []) serves('agent-uc', u.agentId, u.useCaseId, 'remove-agent-use');
  for (const u of m.agentExternalUses ?? []) serves('agent-ext', u.agentId, u.externalUseCaseId, 'remove-agent-external-use');
  for (const u of m.agentMcpUses ?? []) serves('agent-mcp', u.agentId, u.mcpServerId, 'remove-agent-mcp');
  for (const u of m.agentGatewayUses ?? []) serves('agent-gw', u.agentId, u.gatewayId, 'remove-agent-gateway');
  for (const u of m.agentApiUses ?? []) serves('agent-api', u.agentId, u.apiId, 'remove-agent-api');
  for (const u of m.agentApiOpUses ?? []) serves('agent-op', u.agentId, u.apiOperationId, 'remove-agent-api-operation');
  for (const u of m.agentQueryUses ?? []) serves('agent-qs', u.agentId, u.queryServiceId, 'remove-agent-query');
  for (const u of m.agentDelegations ?? []) serves('agent-agent', u.agentId, u.delegateAgentId, 'remove-agent-delegate');
  for (const u of m.agentRags ?? [])
    line('agent-rag', u.agentId, u.ragId, 'access', { reads: true, remove: { kind: 'remove-agent-rag', sourceId: u.agentId, targetId: u.ragId } });
  for (const u of m.actorAgentUses ?? [])
    line('actor-agent', u.agentId, u.actorId, 'serving', { remove: { kind: 'remove-actor-agent', sourceId: u.actorId, targetId: u.agentId } });
  for (const u of m.agentTriggers ?? [])
    line('agent-event', u.eventId, u.agentId, 'triggering', { remove: { kind: 'remove-agent-trigger', sourceId: u.eventId, targetId: u.agentId } });
  for (const g of m.mcpGateways ?? [])
    for (const id of [...(g.mcpServerIds ?? []), ...(g.apiIds ?? []), ...(g.apiOperationIds ?? []), ...(g.useCaseIds ?? []), ...(g.ragIds ?? [])])
      line('gw-exposes', id, g.id, 'serving', { remove: { kind: 'remove-gateway-exposure', sourceId: g.id, targetId: id } });
  for (const r of m.rags ?? []) for (const id of r.sourceReadModelIds ?? [])
    line('rag-source', id, r.id, 'flow', { remove: { kind: 'remove-rag-source', sourceId: r.id, targetId: id } });

  // --- orchestration ----------------------------------------------------------------------------
  for (const w of m.workflows ?? []) {
    line('wf-starts', w.triggerEvent ? eventByName.get(w.triggerEvent) : undefined, w.id, 'triggering', { remove: { kind: 'set-workflow-trigger', id: w.id, triggerEvent: '' } as ModuxCommand });
    for (const id of [w.triggerAggregateId, w.triggerDomainServiceId, w.triggerUseCaseId]) line('wf-trigger', id, w.id, 'triggering', { label: w.triggerEvent });
    for (const s of w.steps ?? []) {
      // a step has its own box; without it on the view, its lines leave from the workflow, with its name
      const clearStep = (field: string): ModuxCommand => ({ kind: 'set-element-field', type: 'workflows', id: w.id, path: ['steps', s.id, field], value: undefined });
      line('wf-step', s.targetUseCaseId, s.id, 'serving', { label: s.name, remove: clearStep('targetUseCaseId') });
      line('wf-undo', s.compensationUseCaseId, s.id, 'serving', { label: t('archi.edge.undoes'), remove: clearStep('compensationUseCaseId') });
      line('wf-agent', s.agentId, s.id, 'serving', { label: s.name, remove: clearStep('agentId') });
      line('wf-form', s.formPageId, s.id, 'serving', { label: s.name, remove: clearStep('formPageId') });
      line('wf-role', s.id, s.roleId, 'serving', { label: s.name, remove: clearStep('roleId') });
      line('wf-timeout', s.id, s.timeoutStepId, 'triggering', {
        label: t('archi.review.expires', { deadline: s.deadline ?? '—' }), remove: clearStep('timeoutStepId'),
      });
      line('wf-next', s.id, s.handoffWorkflowId, 'triggering', { label: s.name });
      for (const before of s.dependsOnStepIds ?? [])
        line('wf-order', before, s.id, 'triggering', { remove: { kind: 'remove-workflow-dependency', workflowId: w.id, id: s.id, dependsOnStepId: before } as ModuxCommand });
    }
  }
  // where a flow splits and where it comes together again; a branch says when it is taken
  for (const g of m.workflowGateways ?? []) {
    const link = (sourceId: string, targetId: string): ModuxCommand => ({ kind: 'remove-workflow-link', sourceId, targetId });
    for (const id of g.sourceIds ?? []) line('wf-link', id, g.id, 'triggering', { remove: link(id, g.id) });
    for (const id of g.targetIds ?? []) line('wf-link', g.id, id, 'triggering', { label: g.branchConditions?.find((c) => c.targetId === id)?.expression, remove: link(g.id, id) });
  }
  for (const p of m.processes ?? []) {
    line('process-trigger', p.triggerAggregateId, p.id, 'triggering', { label: p.triggerEvent });
    for (const s of p.steps ?? []) line('process-step', s.useCaseId, p.id, 'serving', { label: s.name });
  }
  for (const f of m.etlFlows ?? []) for (const s of f.steps ?? [])
    for (const id of [s.operationId ?? s.apiId, s.externalTableId, s.eventId]) line('etl', f.id, id, 'flow', { label: s.name });

  // --- what tells people things -----------------------------------------------------------------
  for (const n of m.notifications ?? []) {
    line('notifies-on', n.eventId, n.id, 'triggering', { remove: { kind: 'set-notification-event', id: n.id, targetId: null } });
    for (const roleId of n.recipientRoleIds ?? []) line('notifies', n.id, roleId, 'serving', { remove: { kind: 'remove-notification-recipient', id: n.id, roleId } });
  }
  for (const d of m.documents ?? []) {
    line('doc-model', d.id, d.modelId, 'access', { reads: true, remove: { kind: 'set-document-model', id: d.id, modelId: null } });
    line('doc-query', d.queryServiceId, d.id, 'serving', { remove: { kind: 'set-document-query', id: d.id, queryServiceId: null, queryOperationId: null } as ModuxCommand });
  }

  // --- data -------------------------------------------------------------------------------------
  const clear = (type: string, id: string, field = 'modelId'): ModuxCommand => ({ kind: 'set-element-field', type, id, path: [field], value: undefined });
  for (const a of m.aiAgents ?? []) line('agent-answer', a.id, a.outputModelId, 'access', { label: t('archi.edge.output'), remove: clear('aiAgents', a.id, 'outputModelId') });
  for (const e of domainEvents) line('carries', e.id, e.modelId, 'access', { reads: true, remove: clear('domainEvents', e.id) });
  for (const e of integrationEvents) {
    line('published-as', e.sourceDomainEventId, e.id, 'triggering', { label: t('archi.edge.publishedAs'), remove: clear('integrationEvents', e.id, 'sourceDomainEventId') });
    line('carries', e.id, e.payloadModelId, 'access', { reads: true, remove: clear('integrationEvents', e.id, 'payloadModelId') });
  }
  for (const bc of m.boundedContexts) {
    // a query reads whatever has the shape of its rows: a read model, or the aggregate itself
    for (const q of bc.queryServices ?? []) for (const o of q.operations ?? []) {
      const set = (field: string): ModuxCommand => ({ kind: 'set-element-field', type: 'queryServices', id: q.id, path: ['operations', o.id, field], value: undefined });
      line('query-in', o.id, o.inputModelId, 'access', { reads: true, label: t('archi.edge.input'), remove: set('inputModelId') });
      line('query-out', o.id, o.outputModelId, 'access', { label: t('archi.edge.output'), remove: set('outputModelId') });
      for (const s of o.searchFields ?? []) line('search-in', o.id, m.models?.find((x) => x.id === o.outputModelId)?.fields?.find((f) => f.name === s.field)?.id, 'access', {
        reads: true, label: t(`archi.edge.searches.${s.weight ?? 'MEDIUM'}`), remove: { kind: 'set-query-search-field', queryServiceId: q.id, id: o.id, field: s.field, on: false } });
      if (o.outputModelId) for (const from of [...m.boundedContexts.flatMap((c) => c.readModels ?? []), ...(m.aggregates ?? [])])
        if (from.modelId === o.outputModelId) line('query-reads', o.id, from.id, 'access', { reads: true, remove: set('outputModelId') });
    }
    for (const r of bc.readModels ?? []) line('shaped-by', r.id, r.modelId, 'association', { label: t('archi.edge.state'), remove: clear('readModels', r.id) });
  }
  // An aggregate IS its state model as far as the reader goes: what the model refers to, it refers to.
  for (const a of m.aggregates ?? []) line('state', a.id, a.modelId, 'association', { label: t('archi.edge.state') });
  for (const e of m.entities ?? []) line('state', e.id, e.modelId, 'association', { label: t('archi.edge.state') });
  for (const r of m.aggregateReferences ?? []) line('agg-ref', r.sourceAggregateId, r.targetAggregateId, 'association', { label: r.label });
  for (const model of m.models ?? []) for (const f of model.fields ?? []) line('field', f.id, f.ref?.id, 'association', { label: f.name });
  for (const x of m.transformations ?? []) {
    for (const i of x.inputs ?? []) line('tr-in', i.modelId, x.id, 'flow', { remove: { kind: 'remove-transformation-input', id: x.id, modelId: i.modelId, fieldId: i.fieldId } as ModuxCommand });
    line('tr-out', x.id, x.output?.modelId, 'flow', { remove: { kind: 'set-transformation-output', id: x.id } });
    line('coded', x.customCodeId, x.id, 'realization');
  }

  // --- the UI -----------------------------------------------------------------------------------
  for (const ui of m.uis ?? []) {
    for (const id of [...(ui.appIds ?? []), ...(ui.pageIds ?? [])])
      line('ui-made-of', id, ui.id, 'realization', { remove: { kind: 'remove-ui-assignment', id: ui.id, targetId: id } });
    for (const id of ui.actorIds ?? []) line('ui-serves', ui.id, id, 'serving', { remove: { kind: 'remove-ui-serving', id: ui.id, targetId: id } });
  }
  for (const s of m.uiShells ?? []) for (const id of s.serviceIds ?? [])
    line('shell-service', s.id, id, 'aggregation', { label: t('archi.edge.shows'), remove: { kind: 'remove-ui-shell-service', id: s.id, targetId: id } });
  for (const app of m.uiApps ?? []) {
    for (const { item } of flatMenu(app.menuItems)) {
      const drop = { kind: 'remove-menu-item', appId: app.id, itemId: item.id, label: item.label } as ModuxCommand;
      for (const id of [item.pageId, item.uiAdapterId, item.aggregateId, item.queryOperationId ?? item.queryServiceId]) line('opens', app.id, id, 'association', { label: item.label, remove: drop });
    }
    line('opens', app.id, app.homePageId ?? app.homeAppId, 'association', { label: t('archi.edge.home'), remove: { kind: 'set-app-home-page', appId: app.id, pageId: null } });
    line('opens', app.id, app.headerPageId, 'association', { label: t('archi.edge.header'), remove: { kind: 'set-app-header-page', appId: app.id, pageId: null } });
    line('opens', app.id, app.viewPageId, 'association', { label: t('archi.edge.view'), remove: { kind: 'set-app-view-page', appId: app.id, pageId: null } });
    line('opens', app.id, app.editPageId, 'association', { label: t('archi.edge.edit'), remove: { kind: 'set-app-edit-page', appId: app.id, pageId: null } });
    line('shows', app.id, app.modelId, 'access', { reads: true, remove: { kind: 'set-app-model', appId: app.id, modelId: null } });
    line('signs-in', app.identityProviderId, app.id, 'serving', { label: t('archi.edge.signsIn'), remove: { kind: 'set-identity-provider', id: app.id, targetId: null } });
  }
  for (const p of m.pages ?? []) {
    line('shows', p.id, p.modelId, 'access', { reads: true, remove: { kind: 'set-page-model', pageId: p.id, modelId: null } });
    line('lists', p.listingQueryServiceId, p.id, 'serving', { label: t('archi.edge.lists'), remove: { kind: 'set-page-listing', pageId: p.id, queryServiceId: null } as ModuxCommand });
    line('opens', p.id, p.crudDetailPageId ?? p.crudDetailAppId, 'association', { label: t('archi.edge.detail') });
    line('opens', p.id, p.crudCreatePageId ?? p.crudCreateAppId, 'association', { label: t('archi.edge.create') });
    (p.wizardSteps ?? []).forEach((s, i) => line('opens', p.id, s.pageId, 'association', { label: `${i + 1}. ${s.label ?? ''}`.trim() }));
    for (const id of [...(p.toolbarGroupIds ?? []), ...(p.bottomBarGroupIds ?? [])])
      line('bar-group', p.id, id, 'aggregation', { remove: { kind: 'remove-page-bar-group', pageId: p.id, id } });
    line('coded', p.customCodeId, p.id, 'realization');
    for (const n of flatContent(p.content)) {
      const set = (patch: Parameters<typeof setNode>[2]) => setNode({ pageId: p.id }, n, patch);
      line('shows', p.id, n.modelId, 'access', { reads: true, remove: set({ modelId: null }) });
      line('lists', n.queryOperationId ?? n.queryServiceId, p.id, 'serving', { label: t('archi.edge.lists'), remove: set({ queryServiceId: null, queryOperationId: null }) });
      line('opens', p.id, n.detailPageId, 'association', { label: t('archi.edge.detail'), remove: set({ detailPageId: null }) });
    }
  }
  for (const g of m.buttonGroups ?? []) {
    for (const b of g.buttons ?? []) line('group-fires', g.id, b.useCaseId ?? b.apiOperationId, 'triggering', { label: b.label });
    for (const id of g.groupIds ?? []) line('subgroup', g.id, id, 'aggregation', { remove: { kind: 'remove-group-subgroup', id: g.id, targetId: id } });
  }
  for (const mk of m.mockups ?? []) line('mockup', mk.id, mk.pageId, 'association', { label: t('archi.edge.mockupOf'), remove: { kind: 'set-mockup-page', id: mk.id, pageId: null } });
  for (const c of m.customCodes ?? []) for (const id of c.usedElementIds ?? [])
    line('code-uses', c.id, id, 'association', { remove: { kind: 'remove-custom-code-use', id: c.id, elementId: id } });

  // --- where it runs and where it answers -------------------------------------------------------
  for (const s of m.services ?? []) {
    for (const id of s.moduleIds ?? []) line('deploys', s.id, id, 'composition', { remove: { kind: 'remove-service-module', id: s.id, targetId: id } as unknown as ModuxCommand });
    for (const id of s.gatewayIds ?? []) line('hosts', s.id, id, 'composition', { remove: { kind: 'remove-reference', type: 'services', id: s.id, field: 'gatewayIds', value: id } });
    for (const id of s.urlIds ?? []) line('answers', s.id, id, 'association', { label: t('archi.edge.answersAt'), remove: { kind: 'remove-service-url', serviceId: s.id, id } });
  }
  // The address says which domain it hangs from: nothing to delete but the address itself.
  for (const u of m.urls ?? []) line('in-domain', domainOf(m, u.url), u.id, 'composition');
  for (const s of m.uiShells ?? []) line('in-domain', domainOf(m, s.url), s.id, 'association');
  for (const bc of m.boundedContexts) {
    line('in-system', bc.parentSystemId, bc.id, 'composition', { remove: { kind: 'set-context-system', id: bc.id, parentSystemId: null } });
    line('signs-in', bc.identityProviderId, bc.id, 'serving', { label: t('archi.edge.signsIn'), remove: { kind: 'set-identity-provider', id: bc.id, targetId: null } });
  }
  for (const s of m.systems ?? []) line('in-system', s.parentSystemId, s.id, 'composition', { remove: { kind: 'set-system-parent', id: s.id, parentSystemId: null } });
  for (const i of m.identityProviders ?? [])
    line('published', i.publishedByExternalSystemId, i.id, 'composition', { remove: { kind: 'set-idp-publisher', id: i.id, targetId: null } });

  for (const n of m.notes ?? []) for (const id of n.targetIds ?? [])
    line('note', n.id, id, 'note', { remove: { kind: 'note-detach', id: n.id, targetId: id } });

  const lines = [...byId.values()];
  cache.set(m, { language: language(), lines });
  return lines;
}

/** Things inside something else that a view shows only through it: a table of an external system, an operation of an API. */
export function containerOf(m: ModuxModel): Map<string, string> {
  const out = new Map<string, string>();
  for (const x of m.externalSystems) for (const el of [...(x.useCases ?? []), ...(x.tables ?? []), ...(x.mcpServers ?? [])]) out.set(el.id, x.id);
  for (const a of m.apis ?? []) for (const o of a.operations ?? []) out.set(o.id, a.id);
  for (const bc of m.boundedContexts) for (const q of bc.queryServices ?? []) for (const o of q.operations ?? []) out.set(o.id, q.id);
  for (const w of m.workflows ?? []) for (const s of w.steps ?? []) out.set(s.id, w.id);
  for (const g of m.gateways ?? []) for (const o of g.operations ?? []) out.set(o.id, g.id);
  for (const { step, ownerId } of operationSteps(m)) out.set(step.id, ownerId);
  for (const x of m.models ?? []) for (const f of x.fields ?? []) out.set(f.id, x.id);
  for (const u of [...m.boundedContexts.flatMap((bc) => bc.useCases ?? []), ...(m.looseUseCases ?? [])]) for (const s of u.steps ?? []) out.set(s.id, u.id);
  return out;
}

/**
 * What takes a drawn line out of the model, by the id it is drawn with; undefined when the line is
 * a consequence of something that is changed somewhere else (a step, an address, a form).
 */
export function lineRemoval(m: ModuxModel, id: string): ModuxCommand[] | undefined {
  let k: RegExpExecArray | null;
  if ((k = /^resolves:(.+)->(.+)$/.exec(id)))
    return [{ kind: 'remove-reference', type: 'requirements', id: k[2], field: 'resolvedByIds', value: k[1] }];
  if (id.startsWith('ar:')) {
    const relationId = id.slice(3);
    const commands: ModuxCommand[] = [{ kind: 'remove-archimate-relation', id: relationId }];
    const relations = m.archimateRelations ?? [];
    const r = relations.find(item => item.id === relationId);
    // One visible realization can represent both an explicit line and a resolver.
    // Keep the resolver while another explicit realization still expresses that fact.
    if (r?.type === 'realization' &&
        m.requirements?.some(req => req.id === r.targetId && req.resolvedByIds?.includes(r.sourceId)) &&
        !relations.some(other => other !== r && other.type === r.type &&
          other.sourceId === r.sourceId && other.targetId === r.targetId)) {
      commands.push({ kind: 'remove-reference', type: 'requirements', id: r.targetId,
        field: 'resolvedByIds', value: r.sourceId });
    }
    return commands;
  }
  if ((k = /^actor-app:(.+)->(.+)$/.exec(id))) return [{ kind: 'remove-actor-app', actorId: k[1], appId: k[2] }];
  if ((k = /^rel:(.+)->(.+)$/.exec(id))) return [{ kind: 'remove-relation', sourceId: k[1], targetId: k[2] }];
  if (id.startsWith('mapping:')) return [{ kind: 'remove-model-mapping', id: id.slice(8) }];
  if ((k = /^uc-model:(.+)->(.+):(in|out|inout)$/.exec(id)))
    return [{ kind: 'set-use-case-contract', id: k[1], ...(k[3] !== 'out' ? { inputModelId: null } : {}), ...(k[3] !== 'in' ? { outputModelId: null } : {}) }];
  if ((k = /^ui-uc:(.+)->(.+)$/.exec(id))) {
    const [, from, useCaseId] = k;
    const page = m.pages?.find((p) => p.id === from);
    if (page) return stopFiring(page, useCaseId);
    const app = m.uiApps?.find((a) => a.id === from);
    return flatMenu(app?.menuItems).filter(({ item }) => item.useCaseId === useCaseId)
      .map(({ item }) => ({ kind: 'remove-menu-item', appId: from, itemId: item.id, label: item.label }));
  }
  // drawn at the container because the thing itself is not on the view
  const found = modelLines(m).filter((l) => l.id === id || drawnId(m, l) === id);
  if (!found.length || found.some((l) => !l.remove)) return undefined;
  return found.flatMap((l) => l.remove!);
}

/** The id a line gets when one of its ends is shown through its container. */
export function drawnId(m: ModuxModel, l: ModelLine, shown?: ReadonlyMap<string, unknown>): string {
  const up = containerOf(m);
  const at = (id: string) => (shown?.has(id) ? id : up.get(id) ?? id);
  return `${l.id.slice(0, l.id.indexOf(':'))}:${at(l.sourceId)}->${at(l.targetId)}`;
}
