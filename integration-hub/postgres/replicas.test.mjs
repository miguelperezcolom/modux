import { test } from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { spawn } from 'node:child_process';
import { randomUUID, randomBytes } from 'node:crypto';
import { mkdtempSync, writeFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Client } from 'pg';
import { openPostgres } from './store.mjs';

const event = (extra = {}) => ({
  id: randomUUID(),
  attempt: 1,
  status: 'dead',
  operation: 'confirm',
  durationMs: 251,
  occurredAt: new Date().toISOString(),
  integrationId: 'erp',
  errorCode: 'TIMEOUT',
  traceId: randomUUID(),
  correlationId: randomUUID(),
  ...extra,
});

test('two HTTP replicas share one transaction history across process loss', { timeout: 30000 }, async (t) => {
  const tenant = 't' + randomUUID(),
    roles = ['agent', 'worker', 'viewer', 'operator', 'approver'];
  const folder = mkdtempSync(join(tmpdir(), 'hub-postgres-'));
  t.after(() => rmSync(folder, { recursive: true, force: true }));
  const config = join(folder, 'config.json');
  const tokens = Object.fromEntries(
    roles.map((role) => ['HUB_TOKEN_' + role.toUpperCase(), randomBytes(32).toString('hex')]),
  );
  writeFileSync(
    config,
    JSON.stringify({
      tenants: [
        {
          id: tenant,
          integrations: [{ id: 'erp', source: 'CRS', target: 'ERP', owner: 'Ops', version: '1', sloMs: 250 }],
          principals: roles.map((role) => ({
            role,
            actor: role,
            tokenEnv: 'HUB_TOKEN_' + role.toUpperCase(),
            integrationId: 'erp',
          })),
        },
      ],
    }),
  );
  const setup = await openPostgres({ migrate: true });
  await setup.close();
  async function replica() {
    const child = spawn(process.execPath, ['server.mjs'], {
      cwd: new URL('../', import.meta.url),
      env: { ...process.env, ...tokens, HUB_CONFIG: config, HUB_PORT: '0', HUB_STORE: 'postgres' },
      stdio: ['ignore', 'pipe', 'inherit'],
    });
    const exited = once(child, 'exit');
    t.after(async () => {
      child.kill();
      await exited;
    });
    const [line] = await Promise.race([
      once(child.stdout, 'data'),
      exited.then(() => {
        throw Error('server exited');
      }),
    ]);
    const url = String(line).trim().split(' ').at(-1);
    for (const path of ['/livez', '/readyz']) assert.equal((await fetch(url + path)).status, 200);
    const api = async (role, path, data, status = 200, key = randomUUID()) => {
      const response = await fetch(url + '/api/' + path, {
        method: data ? 'POST' : 'GET',
        headers: {
          authorization: 'Bearer ' + tokens['HUB_TOKEN_' + role.toUpperCase()],
          'content-type': 'application/json',
          'idempotency-key': key,
        },
        body: JSON.stringify(data),
      });
      const result = await response.json();
      assert.equal(response.status, status, JSON.stringify(result));
      return result;
    };
    return {
      api,
      kill: async () => {
        child.kill('SIGKILL');
        await exited;
      },
    };
  }
  const [a, b] = await Promise.all([replica(), replica()]);
  const both = async (...args) => Promise.all([a.api(...args), b.api(...args)]);
  const e = event();
  assert.deepEqual((await both('agent', 'events', e)).map((v) => v.duplicate).sort(), [false, true]);
  await a.api('agent', 'events', { ...e, durationMs: 3 }, 409);
  const input = { type: 'retry', resourceId: e.id },
    key = randomUUID();
  const [x, y] = await both('operator', 'actions', input, 202, key);
  assert.deepEqual(x, y);
  await both('approver', 'actions/' + x.id + '/approve', {});
  const claims = await both('worker', 'claim', {});
  assert.equal(claims.filter(Boolean).length, 1);
  const first = claims.find(Boolean);
  await (claims[0] ? a : b).kill();
  const other = claims[0] ? b : a;
  assert.equal(await other.api('worker', 'claim', {}), null);
  const db = new Client();
  await db.connect();
  try {
    await db.query('UPDATE actions SET expires=0 WHERE tenant=$1 AND id=$2', [tenant, x.id]);
  } finally {
    await db.end();
  }
  const next = await other.api('worker', 'claim', {});
  assert.equal(next.id, first.id);
  assert.notEqual(next.lease, first.lease);
  const finish = 'actions/' + x.id + '/finish';
  const receipt = { lease: next.lease, durationMs: 20, ok: true, errorCode: '' };
  await other.api('worker', finish, { ...receipt, lease: first.lease }, 409);
  const result = await other.api('worker', finish, receipt);
  const replacement = await replica();
  assert.deepEqual(await replacement.api('worker', finish, receipt), result);
  const state = await replacement.api('viewer', 'state');
  assert.equal(state.integrations[0].volume, 2);
  assert.equal(state.integrations[0].p95Ms, 251);
  assert.equal(state.integrations[0].errorRate, 0.5);
  assert.equal(state.incidents[0].status, 'resolved');
  assert.deepEqual(
    state.audit.map((row) => row.status),
    ['completed', 'running', 'running', 'approved', 'requested'],
  );
  assert.ok(state.audit.every((row) => row.actionId === x.id));
});

test('recovery watermark, isolation, pause and resume across pools', async (t) => {
  const a = await openPostgres({ migrate: true }),
    b = await openPostgres();
  t.after(() => Promise.all([a.close(), b.close()]));
  const tenant = 't' + randomUUID();
  const user = (role) => ({
    tenant,
    actor: role,
    role,
    integrationId: 'erp',
    managed: [],
    integrations: [{ id: 'erp', sloMs: 250 }],
  });
  const agent = user('agent'),
    viewer = user('viewer');
  const delivered = event({ status: 'delivered', errorCode: '' });
  await a.ingest(agent, event());
  await b.ingest(agent, delivered);
  await a.ingest(agent, event({ occurredAt: new Date(Date.now() - 3000).toISOString() }));
  assert.equal((await b.state(viewer)).incidents[0].status, 'resolved');
  assert.equal((await b.state({ ...viewer, tenant: 'other' + tenant })).messages.length, 0);
  for (const type of ['pause', 'resume']) {
    const action = await a.request(
      { ...user('operator'), managed: ['erp'] },
      { type, resourceId: 'erp' },
      randomUUID(),
    );
    await b.decide(user('approver'), action.id, true);
    const claim = await a.claim(user('worker'));
    await b.finish(user('worker'), action.id, { lease: claim.lease, ok: true, durationMs: 0, errorCode: '' });
    assert.equal((await a.state(viewer)).integrations[0].paused, type === 'pause');
  }
});

test('concurrent retention batches preserve replay evidence and active faults', async (t) => {
  const hub = await openPostgres({ migrate: true });
  t.after(() => hub.close());
  const tenant = 't' + randomUUID(),
    agent = { role: 'agent', tenant, integrationId: 'erp', managed: ['erp'] };
  const policy = { tenant, keepDays: 3 };
  const occurredAt = '2020-03-01T10:00:00Z';
  const delivered = event({ occurredAt, status: 'delivered', errorCode: '' });
  await hub.ingest(agent, delivered);
  await hub.ingest(agent, event({ occurredAt }));
  assert.equal((await hub.compact(policy)).attempts, 1);
  const runs = await Promise.all([
    hub.compact({ ...policy, apply: true }),
    hub.compact({ ...policy, apply: true }),
  ]);
  assert.equal(runs.filter((r) => r.runId).length, 1);
  assert.deepEqual(await hub.ingest(agent, delivered), { duplicate: true });
  await assert.rejects(hub.ingest(agent, { ...delivered, durationMs: 3 }), { status: 409 });
  assert.equal(
    (await hub.state({ ...agent, role: 'viewer', integrations: [{ id: 'erp' }] })).messages.length,
    1,
  );
});
