import { test, after } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { stringify } from 'yaml';

const tmp = mkdtempSync(join(tmpdir(), 'offers-'));
after(() => rmSync(tmp, { recursive: true, force: true }));

function fixture(options = {}) {
  const { roles = ['staff', 'support'], version = 'v1', path = '/read', enabled = true, type = 'string' } = options;
  const root = mkdtempSync(join(tmp, 'catalogue-'));
  const apiId = 'api-orders-for-bot', server = 'mcp-orders-for-bot';
  mkdirSync(join(root, 'catalogue'));
  mkdirSync(join(root, 'governance'));
  function entry(name, value) { writeFileSync(join(root, 'catalogue', name + '.yaml'), stringify(value)); }
  entry('agent-bot', { kind: 'agent', id: 'bot', mcp: enabled ? [server] : [], peers: [], rag: options.rag ?? [],
    outputSchema: options.output, systemPrompt: 'never print prompt content' });
  const row = { agentId: 'bot', useCaseId: 'read', apiId, operationId: 'read', toolName: 'read',
    apiVersion: version, intent: 'QUERY', inputClassification: 'NONE', outputClassification: 'NONE',
    decision: enabled ? 'ALLOW' : 'MISSING_INTENT', requiredRoles: roles,
    requiredScopes: options.scopes, approvalRole: options.approvalRole };
  const ledger = { contractVersion: 1, operations: options.duplicate ? [row, row] : [row], retrieval: [] };
  writeFileSync(join(root, 'governance/contract.json'), JSON.stringify(ledger));
  if (enabled) {
    entry(server, { kind: 'mcp', id: server, url: 'http://api/' + apiId + '/mcp',
      callerToken: 'EXCHANGE', tokenAudience: 'api' });
    const route = '/' + version + path;
    const op = { operationId: 'read', 'x-modux-api-version': version, 'x-modux-intent': 'QUERY',
      summary: options.summary, responses: { 200: { content: { 'application/json': {
        schema: { $ref: '#/components/schemas/Order' } } } } } };
    const spec = { paths: { [route]: { post: op } }, components: { schemas: {
      Order: { properties: { details: { $ref: '#/components/schemas/Detail' } } },
      Detail: { properties: { status: { type } } }
    } } };
    entry(apiId, { kind: 'apimcp', id: apiId, auth: { type: 'TOKEN_EXCHANGE' }, baseUrl: 'http://orders',
      tools: [{ operation: 'POST ' + route, toolName: 'read', requiredRoles: options.actualRoles ?? roles }],
      spec: stringify(spec) });
  }
  return root;
}

function compare(from, to, status, ...expected) {
  const result = spawnSync(process.execPath, ['compare.mjs', from, to], { cwd: import.meta.dirname, encoding: 'utf8' });
  assert.equal(result.status, status, result.stdout + result.stderr);
  assert.doesNotMatch(result.stdout + result.stderr, /never print|Detail|support/);
  const report = JSON.parse(result.stdout);
  if (status === 2) assert.ok(report.error);
  else assert.deepEqual(report.changes.map(c => c.kind), expected);
}

test('reordering roles or editing operation summaries creates no drift', () => {
  compare(fixture(), fixture({ roles: ['support', 'staff'], summary: 'Updated docs' }), 0);
});

test('adding, changing or dropping the second approver needs a review', () => {
  const second = fixture({ approvalRole: 'manager' });
  compare(fixture(), second, 1, 'access-changed');
  compare(second, fixture({ approvalRole: 'director' }), 1, 'access-changed');
  compare(second, fixture(), 1, 'access-changed');
});

test('wire and transitive schema drift need a version increase', () => {
  const old = fixture();
  for (const change of [{ type: 'integer' }, { path: '/lookup' }, { version: 'v0' }]) {
    compare(old, fixture(change), 1, 'unversioned-operation-change');
  }
  compare(old, fixture({ type: 'integer', version: 'v2' }), 0, 'version-increased');
});

test('a version increase does not waive access review', () => {
  compare(fixture(), fixture({ roles: ['guest'], version: 'v2' }), 1, 'roles-changed', 'version-increased');
  compare(fixture(), fixture({ scopes: ['write'] }), 1, 'access-changed');
  compare(fixture({ enabled: false }), fixture(), 1, 'grant-added');
  compare(fixture(), fixture({ enabled: false }), 1, 'grant-removed');
  compare(fixture(), fixture({ rag: ['reports'] }), 1, 'rag-grant-added');
  compare(fixture(), fixture({ output: { type: 'object' } }), 1, 'agent-output-changed');
});

test('missing, ambiguous or inconsistent artifacts fail separately', () => {
  const old = fixture();
  for (const bad of [tmp, fixture({ duplicate: true }), fixture({ actualRoles: ['guest'] })]) compare(old, bad, 2);
});
