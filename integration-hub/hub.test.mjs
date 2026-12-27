import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID, randomBytes } from 'node:crypto';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { openHub } from './hub.mjs';
import { server, identities } from './server.mjs';

const policy = { id: 'erp', source: 'CRS', target: 'ERP', version: '1.0', sloMs: 250, owner: 'Ops' };
const user = (role, actor = role) => ({
  role,
  actor,
  tenant: 'north',
  integrations: [policy],
  managed: ['erp'],
  integrationId: 'erp',
});
const worker = user('worker'),
  agent = user('agent'),
  viewer = user('viewer'),
  operator = user('operator'),
  approver = user('approver');
const event = (extra = {}) => ({
  id: randomUUID(),
  integrationId: 'erp',
  operation: 'confirm',
  attempt: 1,
  correlationId: randomUUID(),
  traceId: randomUUID(),
  status: 'dead',
  durationMs: 5000,
  errorCode: 'TIMEOUT',
  occurredAt: new Date().toISOString(),
  ...extra,
});
const receipt = (a) => ({ lease: a.lease, ok: true, durationMs: 71, errorCode: '' });
const start = (t) => {
  const hub = openHub(':memory:');
  t.after(() => hub.close());
  return hub;
};
const rejects = (status, fn) => assert.throws(fn, (e) => e.status === status);

test('HTTP through a scoped worker, duplicate proposals and receipts, operator and distinct approver', async (t) => {
  const h = start(t),
    roles = ['agent', 'viewer', 'operator', 'approver', 'worker'];
  const tokens = Object.fromEntries(roles.map((role) => [role, randomBytes(32).toString('hex')]));
  const env = Object.fromEntries(roles.map((r) => ['HUB_TOKEN_' + r.toUpperCase(), tokens[r]]));
  const cfg = [
    {
      id: 'north',
      integrations: [policy],
      principals: roles.map((role) => ({
        role,
        actor: role,
        tokenEnv: 'HUB_TOKEN_' + role.toUpperCase(),
        integrationId: 'erp',
      })),
    },
  ];
  const app = server(
    h,
    identities(cfg, env, (x) => x),
  );
  await new Promise((resolve) => app.listen(0, '127.0.0.1', resolve));
  t.after(() => app.close());
  async function api(role, path, body, status = 200, key = randomUUID()) {
    const res = await fetch('http://127.0.0.1:' + app.address().port + '/api/' + path, {
      method: body ? 'POST' : 'GET',
      headers: {
        Authorization: 'Bearer ' + tokens[role],
        'Content-Type': 'application/json',
        'Idempotency-Key': key,
      },
      body: body ? JSON.stringify(body) : undefined,
    });
    const out = await res.json();
    assert.equal(res.status, status, JSON.stringify(out));
    return out;
  }
  await api('missing', 'state', null, 401);
  const e = event(),
    e2 = event();
  await api('viewer', 'events', e, 403);
  await api('agent', 'events', { ...e, payload: 'private' }, 400);
  await api('agent', 'events', { ignore: 'x'.repeat(9000) }, 413);
  await api('agent', 'events', e);
  await api('agent', 'events', e2);
  assert.equal((await api('agent', 'events', e)).duplicate, true);
  await api('agent', 'state', null, 403);
  let s = await api('viewer', 'state');
  assert.equal(s.incidents.length, 1);
  assert.equal(s.incidents[0].count, 2);
  assert.equal(s.integrations[0].p95Ms, 5000);
  await api('operator', 'actions', { type: 'acknowledge', resourceId: s.incidents[0].id }, 202);
  const input = { type: 'retry', resourceId: e.id },
    key = randomUUID();
  await api('viewer', 'actions', input, 403);
  const a = await api('operator', 'actions', input, 202, key);
  assert.deepEqual(await api('operator', 'actions', input, 202, key), a);
  await api('operator', 'actions', input, 409);
  await api('operator', 'actions', { ...input, resourceId: e2.id }, 409, key);
  assert.equal(await api('worker', 'claim', {}), null);
  await api('operator', 'actions/' + a.id + '/approve', {}, 403);
  await api('approver', 'actions/' + a.id + '/approve', {});
  const claim = await api('worker', 'claim', {});
  assert.equal(claim.id, a.id);
  assert.equal(claim.attempt, 1);
  assert.equal(await api('worker', 'claim', {}), null);
  for (let i = 0; i < 2; i++) await api('worker', 'actions/' + a.id + '/finish', receipt(claim));
  s = await api('viewer', 'state');
  assert.equal(s.incidents[0].count, 1);
  assert.equal(s.incidents[0].assignee, 'operator');
  assert.equal(s.integrations[0].pending, 1);
  assert.equal(s.messages.length, 3);
  assert.deepEqual(
    s.audit
      .filter((x) => x.actionId === a.id)
      .map((x) => x.status)
      .reverse(),
    ['requested', 'approved', 'running', 'completed'],
  );
  assert.ok(!JSON.stringify(s).includes(claim.lease));
});

test('restart preserves observations and requests, duplicate delivery cannot reopen an incident', (t) => {
  const dir = mkdtempSync(join(tmpdir(), 'hub-')),
    file = join(dir, 'state.db');
  let h = openHub(file);
  t.after(() => {
    h.close();
    rmSync(dir, { recursive: true });
  });
  const e = event(),
    input = { type: 'retry', resourceId: e.id },
    key = randomUUID();
  h.ingest(agent, e);
  const a = h.request(operator, input, key);
  h.close();
  h = openHub(file);
  assert.deepEqual(h.request(operator, input, key), a);
  rejects(403, () => h.decide(user('approver', 'operator'), a.id, true));
  h.ingest(agent, { ...e, attempt: 2, status: 'delivered', errorCode: '' });
  assert.equal(h.decide(approver, a.id, true).status, 'failed');
  assert.equal(h.claim(worker), null);
  h.ingest(agent, e);
  assert.equal(h.state(viewer).incidents[0].status, 'resolved');
});

test('agent scope, tenant separation, strict metadata, stale and conflicting attempts', (t) => {
  const h = start(t),
    e = event();
  for (const bad of [
    { correlationId: 'Customer 1' },
    { extra: 'notes' },
    { errorCode: 'customer name' },
    { durationMs: -1 },
    { operation: 'GET /orders' },
  ])
    rejects(400, () => h.ingest(agent, { ...e, ...bad }));
  rejects(403, () => h.ingest(agent, { ...e, integrationId: 'crm' }));
  h.ingest(agent, e);
  rejects(409, () => h.ingest(agent, { ...e, attempt: 3 }));
  rejects(409, () => h.ingest(agent, { ...e, errorCode: 'UNKNOWN' }));
  assert.equal(h.state({ ...viewer, tenant: 'south' }).messages.length, 0);
  rejects(404, () =>
    h.request({ ...operator, tenant: 'south' }, { type: 'retry', resourceId: e.id }, randomUUID()),
  );
  rejects(409, () =>
    h.request({ ...operator, managed: [] }, { type: 'retry', resourceId: e.id }, randomUUID()),
  );
  const a = h.request(operator, { type: 'retry', resourceId: e.id }, randomUUID());
  rejects(404, () => h.decide({ ...approver, tenant: 'south' }, a.id, true));
  h.decide(approver, a.id, false);
  assert.equal(h.claim(worker), null);
});

test('pause is applied only on a valid worker receipt, resume is a new decision', (t) => {
  const h = start(t);
  for (const type of ['pause', 'resume']) {
    const a = h.request(operator, { type, resourceId: 'erp' }, randomUUID());
    h.decide(approver, a.id, true);
    assert.equal(h.state(viewer).integrations[0].paused, type === 'resume');
    const job = h.claim(worker);
    rejects(403, () => h.finish({ ...worker, integrationId: 'crm' }, a.id, receipt(job)));
    rejects(409, () => h.finish(worker, a.id, { ...receipt(job), lease: randomUUID() }));
    h.finish(worker, a.id, receipt(job));
    assert.equal(h.state(viewer).integrations[0].paused, type === 'pause');
  }
});

test('expired lease retains the action identity, fences previous receipts and resolves on success', (t) => {
  t.mock.timers.enable({ apis: ['Date'], now: Date.now() });
  const h = start(t),
    e = event();
  h.ingest(agent, e);
  const a = h.request(operator, { type: 'retry', resourceId: e.id }, randomUUID());
  h.decide(approver, a.id, true);
  const first = h.claim(worker);
  t.mock.timers.tick(61000);
  const second = h.claim(worker);
  assert.equal(first.id, second.id);
  rejects(409, () => h.finish(worker, a.id, receipt(first)));
  h.finish(worker, a.id, receipt(second));
  assert.equal(h.state(viewer).incidents[0].status, 'resolved');
});

test('adapter recovers the committed result after a lost response without repeating the effect', async (t) => {
  const { processOne } = await import('./worker.mjs');
  const h = start(t),
    token = randomBytes(32).toString('hex'),
    app = server(h, new Map([[token, worker]]));
  await new Promise((resolve) => app.listen(0, '127.0.0.1', resolve));
  t.after(() => app.close());
  t.mock.timers.enable({ apis: ['Date'], now: Date.now() });
  const e = event();
  h.ingest(agent, e);
  const a = h.request(operator, { type: 'retry', resourceId: e.id }, randomUUID());
  h.decide(approver, a.id, true);
  const results = new Map();
  let effects = 0;
  const options = {
    origin: 'http://127.0.0.1:' + app.address().port,
    token,
    execute: async (job) => {
      assert.equal(job.resourceId, e.id);
      assert.equal(job.attempt, 1);
      if (results.has(job.id)) return results.get(job.id);
      effects++;
      results.set(job.id, { ok: true, durationMs: 12, errorCode: '' });
      throw Error('Lost response');
    },
  };
  await assert.rejects(processOne(options), /Lost response/);
  assert.equal(await processOne(options), null);
  t.mock.timers.tick(61000);
  assert.equal((await processOne(options)).status, 'completed');
  assert.equal(effects, 1);
  assert.equal(h.state(viewer).integrations[0].pending, 0);
});

test('fresh gateway IDs recover an operation but never imply business redelivery', (t) => {
  const h = start(t);
  const sender = { ...agent, managed: [] },
    reader = { ...viewer, managed: [] };
  const failed = event({ occurredAt: new Date(Date.now() - 10000).toISOString() });
  h.ingest(sender, failed);
  let s = h.state(reader);
  assert.equal(s.integrations[0].pending, 0);
  assert.equal(s.incidents[0].count, 1);
  h.ingest(sender, event({ operation: 'another', status: 'delivered', errorCode: '' }));
  assert.equal(h.state(reader).incidents[0].status, 'open');
  h.ingest(sender, event({ status: 'delivered', errorCode: '' }));
  h.ingest(sender, { ...failed, id: randomUUID() });
  s = h.state(reader);
  assert.equal(s.incidents.length, 1);
  assert.equal(s.incidents[0].status, 'resolved');
  assert.equal(s.messages.find((m) => m.id === failed.id).status, 'dead');
  assert.equal(s.integrations[0].errorRate, 0.5);
});

test('pending does not resolve a managed fault and stale retry leases are not reissued', (t) => {
  t.mock.timers.enable({ apis: ['Date'], now: Date.now() });
  const h = start(t),
    e = event();
  h.ingest(agent, e);
  const a = h.request(operator, { type: 'retry', resourceId: e.id }, randomUUID());
  h.decide(approver, a.id, true);
  h.claim(worker);
  const pause = h.request(operator, { type: 'pause', resourceId: 'erp' }, randomUUID());
  h.decide(approver, pause.id, true);
  const stop = h.claim(worker);
  assert.equal(stop.id, pause.id);
  h.finish(worker, stop.id, receipt(stop));
  t.mock.timers.tick(61000);
  assert.equal(h.claim(worker), null);
  h.ingest(agent, { ...e, attempt: 2, status: 'pending', errorCode: '' });
  assert.equal(h.state(viewer).incidents[0].status, 'open');
  h.ingest(agent, { ...e, attempt: 3, status: 'delivered', errorCode: '' });
  const resume = h.request(operator, { type: 'resume', resourceId: 'erp' }, randomUUID());
  h.decide(approver, resume.id, true);
  const startJob = h.claim(worker);
  h.finish(worker, startJob.id, receipt(startJob));
  assert.equal(h.claim(worker), null);
  assert.equal(h.state(viewer).actions.find((x) => x.id === a.id).status, 'failed');
  assert.equal(h.state(viewer).incidents[0].status, 'resolved');
});

test('same reviewer can recover a lost decision response, but cannot reverse it or bypass pause', (t) => {
  const h = start(t),
    e = event();
  h.ingest(agent, e);
  const retry = h.request(operator, { type: 'retry', resourceId: e.id }, randomUUID());
  const pause = h.request(operator, { type: 'pause', resourceId: 'erp' }, randomUUID());
  const approved = h.decide(approver, pause.id, true);
  assert.deepEqual(h.decide(approver, pause.id, true), approved);
  rejects(409, () => h.decide(approver, pause.id, false));
  const job = h.claim(worker);
  h.finish(worker, job.id, receipt(job));
  rejects(409, () => h.decide(approver, retry.id, true));
  assert.equal(h.decide(approver, retry.id, false).status, 'rejected');
  assert.equal(h.decide(approver, retry.id, false).status, 'rejected');
  assert.equal(h.state(viewer).audit.filter((x) => x.actionId === retry.id).length, 2);
});
