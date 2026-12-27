// Reference connector for a synthetic reservation. No real endpoint, broker or credential required.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { randomBytes, randomUUID } from 'node:crypto';
import { createServer } from 'node:http';
import { once } from 'node:events';
import { tmpdir } from 'node:os';
import { mkdtempSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { openHub } from './hub.mjs';
import { server } from './server.mjs';
import { processOne } from './worker.mjs';

async function listen(t, app) {
  app.listen(0, '127.0.0.1');
  await once(app, 'listening');
  t.after(() => app.close());
  return 'http://127.0.0.1:' + app.address().port;
}

test('reservation outbox → HTTP 503 → two-person retry → one durable PMS posting despite a lost reply', async (t) => {
  const dir = mkdtempSync(join(tmpdir(), 'hub-booking-'));
  const connector = new DatabaseSync(join(dir, 'connector.db'));
  const pms = new DatabaseSync(join(dir, 'pms.db'));
  const hub = openHub(join(dir, 'hub.db'));
  t.after(() => {
    connector.close();
    pms.close();
    hub.close();
    rmSync(dir, { recursive: true });
  });
  const messageId = randomUUID();
  connector.exec(
    'CREATE TABLE outbox(id TEXT PRIMARY KEY,reference TEXT,amount INTEGER,attempt INTEGER,delivered INTEGER)',
  );
  connector
    .prepare('INSERT INTO outbox VALUES(?,?,?,1,0)')
    .run(messageId, 'SYNTHETIC-PRIVATE-REFERENCE', 4200);
  pms.exec('CREATE TABLE postings(messageId TEXT PRIMARY KEY,reference TEXT,amount INTEGER)');
  let requests = 0;
  const destination = await listen(
    t,
    createServer(async (req, res) => {
      let body = '';
      for await (const part of req) body += part;
      if (++requests === 1) {
        res.writeHead(503).end();
        return;
      }
      const { reference, amount } = JSON.parse(body);
      // At the receiver, message ID is the stable business key across all approved attempts.
      pms
        .prepare('INSERT INTO postings VALUES(?,?,?) ON CONFLICT(messageId) DO NOTHING')
        .run(req.headers['idempotency-key'], reference, amount);
      if (requests === 2) {
        res.destroy();
        return;
      } // Server committed, but its response never arrived.
      res.writeHead(204).end();
    }),
  );
  const base = {
    tenant: 'demo',
    integrationId: 'booking',
    managed: ['booking'],
    integrations: [{ id: 'booking', sloMs: 250 }],
  };
  const roles = ['agent', 'operator', 'approver', 'worker', 'viewer'];
  const tokens = Object.fromEntries(roles.map((role) => [role, randomBytes(32).toString('hex')]));
  const origin = await listen(
    t,
    server(hub, new Map(roles.map((role) => [tokens[role], { ...base, actor: role, role }]))),
  );
  async function api(role, path, body, key = randomUUID()) {
    const response = await fetch(origin + '/api/' + path, {
      method: body ? 'POST' : 'GET',
      headers: {
        Authorization: 'Bearer ' + tokens[role],
        'Content-Type': 'application/json',
        'Idempotency-Key': key,
      },
      body: body ? JSON.stringify(body) : undefined,
    });
    assert.ok(response.ok);
    return response.json();
  }
  async function post(id, attempt) {
    const row = connector
      .prepare('SELECT reference,amount FROM outbox WHERE id=? AND delivered=0 AND attempt=?')
      .get(id, attempt);
    assert.ok(row);
    return fetch(destination, {
      method: 'POST',
      headers: { 'Idempotency-Key': id },
      body: JSON.stringify(row),
    });
  }
  assert.equal((await post(messageId, 1)).status, 503);
  await api('agent', 'events', {
    integrationId: 'booking',
    operation: 'postBooking',
    id: messageId,
    attempt: 1,
    traceId: randomUUID(),
    correlationId: randomUUID(),
    durationMs: 23,
    occurredAt: new Date().toISOString(),
    status: 'dead',
    errorCode: 'UPSTREAM_5XX',
  });
  const request = { type: 'retry', resourceId: messageId },
    key = randomUUID();
  const proposal = await api('operator', 'actions', request, key);
  assert.deepEqual(await api('operator', 'actions', request, key), proposal);
  assert.equal(requests, 1);
  await api('approver', 'actions/' + proposal.id + '/approve', {});
  t.mock.timers.enable({ apis: ['Date'], now: Date.now() });
  const run = () =>
    processOne({
      origin,
      token: tokens.worker,
      execute: async (job) => {
        assert.equal(job.id, proposal.id);
        assert.equal(job.type, 'retry');
        const saved = connector.prepare('SELECT delivered FROM outbox WHERE id=?').get(job.resourceId);
        if (!saved.delivered) {
          const response = await post(job.resourceId, job.attempt);
          assert.equal(response.status, 204);
          connector.prepare('UPDATE outbox SET delivered=1 WHERE id=?').run(job.resourceId);
        }
        return { ok: true, errorCode: '', durationMs: 12 };
      },
    });
  await assert.rejects(run(), /fetch failed/);
  assert.equal(await run(), null);
  t.mock.timers.tick(61000);
  assert.equal((await run()).status, 'completed');
  assert.equal(requests, 3);
  assert.equal(pms.prepare('SELECT sum(amount) total FROM postings').get().total, 4200);
  const state = await api('viewer', 'state');
  assert.equal(state.incidents[0].status, 'resolved');
  assert.equal(state.integrations[0].pending, 0);
  assert.equal(state.messages.length, 2);
  assert.ok(!JSON.stringify(state).includes('SYNTHETIC-PRIVATE-REFERENCE'));
});
