import { expect, it } from 'vitest';
import { ModelStore } from '../../store/store.js';
import { agentReview, reviewShape } from '../agent-review.js';

it('separates direct and gateway tools, keeps undefined operation kinds unknown and lists access declarations', () => {
  const store = ModelStore.from({
    aiAgents: [{ id: 'a', allowedUseCaseIds: ['u', 'removed'], mcpGatewayIds: ['g'] }],
    mcpGateways: [{ id: 'g', useCaseIds: ['v'], apiIds: ['api'] }],
    roles: [{ id: 'role', name: 'Clerk', allowedUseCaseIds: ['u'] },
      { id: 'guest', anonymous: true, allowedUseCaseIds: ['u'] }],
    useCases: [{ id: 'u', exposedAsRest: true, allowedRoles: ['Lead', 'role'], allowedScopes: ['sales.read'], permissionId: 'orders' },
      { id: 'v', aiOperationType: 'COMMAND', exposedAsMcp: true, publicAccess: true }],
  });
  const [review] = agentReview(store, 'a');
  expect(review.tools).toMatchObject([
    { id: 'u', kind: 'unknown', rest: true, mcp: false, roles: ['Lead', 'Clerk'], anonymous: ['guest'],
      scopes: ['sales.read'], permission: 'orders' },
    { id: 'removed', missing: true },
  ]);
  expect(review.gateways[0]).toMatchObject({ apis: ['api'], tools: [{ id: 'v', kind: 'COMMAND', mcp: true, publicAccess: true }] });
  expect(store.changes()).toEqual({ written: [], deleted: [] });
});

it('follows mixins, entities, value objects, recursive references and repeated paths', () => {
  const store = ModelStore.from({
    models: [
      { id: 'in', fields: [{ name: 'first', entityId: 'entity' }, { name: 'second', valueObjectId: 'vo', collection: true }] },
      { id: 'contact', mixinModelIds: ['shared'], fields: [{ name: 'next', modelId: 'contact' }, { name: 'gone', modelId: 'absent' }] },
      { id: 'shared', fields: [{ name: 'name', piiClassification: 'PII' }, { name: 'ordinary', piiClassification: 'NONE' }] },
    ],
    entities: [{ id: 'entity', modelId: 'contact' }], valueObjects: [{ id: 'vo', modelId: 'contact' }],
  });
  expect(reviewShape(store, 'in')).toEqual(['first', 'second[]'].flatMap(prefix => [
    { path: prefix + '.name', level: 'PII' }, { path: prefix + '.next', level: 'unknown' },
    { path: prefix + '.gone', level: 'unknown' },
  ]));
});

it('bounds delegation cycles and includes workflow, answer and RAG source risks without copying private content', () => {
  const store = ModelStore.from({
    aiAgents: [{ id: 'a', delegateAgentIds: ['b', 'c'], systemPrompt: 'private' },
      { id: 'b', delegateAgentIds: ['a', 'c', 'missing'], ragIds: ['docs'], outputModelId: 'shape' }, { id: 'c' }],
    workflows: [{ id: 'w', steps: [{ name: 'Answer', agentId: 'b' }] }],
    rags: [{ id: 'docs', sourceReadModelIds: ['view'], contentSources: [{ type: 'WEB', uri: 'private' }], sourceApiIds: ['remote'] }],
    readModels: [{ id: 'view', aggregateId: 'agg' }], aggregates: [{ id: 'agg', modelId: 'shape' }],
    models: [{ id: 'shape', fields: [{ name: 'report', piiClassification: 'SENSITIVE', description: 'private' }] }],
  });
  const review = agentReview(store, 'a');
  expect(review.map(a => a.id)).toEqual(['a', 'b', 'c']);
  expect(review[1].delegates.at(-1)).toMatchObject({ id: 'missing', missing: true });
  const risk = [{ path: 'report', level: 'SENSITIVE' }];
  expect(review[1]).toMatchObject({ answer: risk, workflows: [{ id: 'w', step: 'Answer' }],
    rags: [{ content: ['WEB'], apis: ['remote'], reads: [{ findings: risk }] }] });
  expect(JSON.stringify(review)).not.toContain('private');
});
