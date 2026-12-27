import { asList, nested, type Element, type ModelStore } from '../store/store.js';

const text = (value: unknown) => typeof value === 'string' ? value : '';
const ids = (value: unknown) => [...new Set(asList(value).filter(id => text(id)))];
const label = (element: Element) => text(element.name) || element.id;
type Reference = { id: string; name: string; missing: boolean };

function reference(store: ModelStore, type: string, id: string): Reference {
  const item = store.get(type, id);
  return { id, name: item ? label(item) : id, missing: !item };
}

type Finding = { path: string; level: 'PII' | 'SENSITIVE' | 'unknown' };

/** Walk a path at a time so two uses of a model stay visible. A cut traversal is marked explicitly. */
export function reviewShape(store: ModelStore, modelId: string): Finding[] {
  const issues: Finding[] = [];
  let budget = 1000;
  function walk(id: string, prefix: string, stack: Set<string>) {
    const model = store.get('models', id);
    if (!model || stack.has(id) || stack.size >= 32 || --budget < 0) {
      issues.push({ path: prefix || id, level: 'unknown' });
      return;
    }
    const ancestors = new Set(stack).add(id);
    for (const mixin of ids(model.mixinModelIds)) {
      if (budget < 0) return;
      walk(mixin, prefix, ancestors);
    }
    for (const field of nested(model.fields)) {
      if (budget < 0) return;
      const path = [prefix, label(field)].filter(Boolean).join('.') + (field.collection ? '[]' : '');
      const level = field.piiClassification;
      if (level === 'PII' || level === 'SENSITIVE') issues.push({ path, level });
      else if (level && level !== 'NONE') issues.push({ path, level: 'unknown' });
      const ref = text(field.modelId);
      if (ref) walk(ref, path, ancestors);
      for (const [type, key] of [['entities', 'entityId'], ['valueObjects', 'valueObjectId']] as const) {
        const target = text(field[key]);
        if (!target) continue;
        const shape = text(store.get(type, target)?.modelId);
        if (shape) walk(shape, path, ancestors);
        else issues.push({ path, level: 'unknown' });
      }
    }
  }
  if (modelId) walk(modelId, '', new Set());
  return issues;
}

function tool(store: ModelStore, id: string) {
  const uc = store.get('useCases', id);
  const actors = store.all('roles');
  const links = actors.filter(role => ids(role.allowedUseCaseIds).includes(id));
  const named = actors.filter(role => !role.anonymous);
  const roles = new Set(ids(uc?.allowedRoles).map(value => {
    const role = named.find(r => r.name === value) ?? named.find(r => r.id === value);
    return role ? label(role) : value;
  }));
  for (const role of links) if (!role.anonymous) roles.add(label(role));
  return {
    ...reference(store, 'useCases', id),
    kind: uc?.aiOperationType === 'QUERY' || uc?.aiOperationType === 'COMMAND' ? uc.aiOperationType : 'unknown',
    rest: uc?.exposedAsRest === true, mcp: uc?.exposedAsMcp === true,
    publicAccess: uc?.publicAccess === true,
    anonymous: links.filter(role => role.anonymous).map(label),
    approver: text(uc?.approvalRoleId) ? reference(store, 'roles', text(uc?.approvalRoleId)) : undefined,
    roles: [...roles], scopes: ids(uc?.allowedScopes), permission: text(uc?.permissionId),
    input: reviewShape(store, text(uc?.inputModelId)),
    output: reviewShape(store, text(uc?.outputModelId)),
  };
}

function knowledge(store: ModelStore, id: string) {
  const rag = store.get('rags', id);
  const reads = ids(rag?.sourceReadModelIds).map(readId => {
    const read = store.get('readModels', readId);
    const model = text(read?.modelId) || text(store.get('aggregates', text(read?.aggregateId))?.modelId);
    return { ...reference(store, 'readModels', readId), findings: model
      ? reviewShape(store, model) : [{ path: readId, level: 'unknown' as const }] };
  });
  // Source URIs, prompts and example values have no place in this report.
  return { ...reference(store, 'rags', id), reads,
    content: nested(rag?.contentSources).map(source =>
      ['REPO', 'WEB', 'FTP'].includes(text(source.type)) ? text(source.type) : '?'),
    tables: ids(rag?.sourceExternalTableIds), apis: ids(rag?.sourceApiIds),
    systems: ids(rag?.sourceExternalSystemIds), contexts: ids(rag?.sourceBoundedContextIds),
  };
}

function surface(store: ModelStore, item?: Element, gateway = false) {
  return {
    tools: ids(gateway ? item?.useCaseIds : item?.allowedUseCaseIds).map(id => tool(store, id)),
    rags: ids(item?.ragIds).map(id => knowledge(store, id)),
    apis: ids(gateway ? item?.apiIds : item?.allowedApiIds),
    operations: ids(gateway ? item?.apiOperationIds : item?.allowedApiOperationIds),
    servers: ids(gateway ? item?.mcpServerIds : item?.allowedMcpServerIds),
    external: ids(item?.allowedExternalUseCaseIds), queries: ids(item?.allowedQueryServiceIds),
  };
}

function inspect(store: ModelStore, id: string) {
  const agent = store.get('aiAgents', id);
  return {
    ...reference(store, 'aiAgents', id), externalAgent: agent?.external === true,
    ...surface(store, agent),
    answer: reviewShape(store, text(agent?.outputModelId)),
    delegates: ids(agent?.delegateAgentIds).map(target => reference(store, 'aiAgents', target)),
    gateways: ids(agent?.mcpGatewayIds).map(target => ({
      ...reference(store, 'mcpGateways', target), ...surface(store, store.get('mcpGateways', target), true),
    })),
    workflows: store.all('workflows').flatMap(workflow => nested(workflow.steps)
      .filter(step => step.agentId === id)
      .map(step => ({ id: workflow.id, name: label(workflow), step: label(step) }))),
  };
}

/** One section per reachable agent. Keep each delegation edge, even for cycles and shared delegates. */
export function agentReview(store: ModelStore, root: string) {
  const queue = new Set([root]);
  const result: ReturnType<typeof inspect>[] = [];
  for (const id of queue) {
    const section = inspect(store, id);
    result.push(section);
    for (const delegate of section.delegates) if (!delegate.missing) queue.add(delegate.id);
  }
  return result;
}

export type AgentReview = ReturnType<typeof inspect>;
