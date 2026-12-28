import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { Client } from 'pg';
import { openPostgres } from './store.mjs';

const agent = () => ({
  tenant: 't' + randomUUID(),
  role: 'agent',
  actor: 'sender',
  integrationId: 'erp',
  managed: ['erp'],
});
const event = (extra = {}) => ({
  id: randomUUID(),
  operation: 'ship',
  integrationId: 'erp',
  durationMs: 23,
  attempt: 1,
  status: 'delivered',
  errorCode: '',
  occurredAt: new Date().toISOString(),
  traceId: randomUUID(),
  correlationId: randomUUID(),
  ...extra,
});
async function setup(t) {
  const hub = await openPostgres({ max: 2, migrate: true });
  const db = new Client();
  await db.connect();
  t.after(async () => {
    await db.end();
    await hub.close();
  });
  return { hub, db };
}
test('waiting submissions share bounded commits and do not exhaust the pool', async (t) => {
  const { hub, db } = await setup(t);
  const a = agent(),
    b = agent();
  await db.query('SELECT pg_advisory_lock(1836020857, hashtext($1))', [a.tenant]);
  const pending = Array.from({ length: 66 }, () => hub.ingest(a, event()));
  const all = Promise.all(pending);
  try {
    assert.deepEqual(await hub.ingest(b, event()), { duplicate: false });
    assert.equal((await db.query('SELECT id FROM events WHERE tenant=$1', [a.tenant])).rowCount, 0);
  } finally {
    await db.query('SELECT pg_advisory_unlock_all()');
  }
  assert.equal((await all).length, 66);
  const commits = await db.query(
    'SELECT count(*)::int AS size FROM events WHERE tenant=$1 GROUP BY xmin ORDER BY size',
    [a.tenant],
  );
  assert.deepEqual(
    commits.rows.map((r) => r.size),
    [1, 1, 32, 32],
  );
});

test('each submission gets its own validation and replay outcome, even after retention', async (t) => {
  const { hub, db } = await setup(t);
  const p = agent(),
    old = event({ occurredAt: '2020-01-01T10:00:00Z' }),
    fresh = event();
  await hub.ingest(p, old);
  await hub.compact({ tenant: p.tenant, keepDays: 1, apply: true });
  const requests = [
    event(),
    old,
    event({ integrationId: 'other' }),
    fresh,
    event({ durationMs: -1 }),
    { ...old, durationMs: 4 },
    fresh,
    { ...fresh, durationMs: 8 },
  ];
  const result = await Promise.all(
    requests.map((e) =>
      hub.ingest(p, e).then(
        (x) => x.duplicate,
        (err) => err.status,
      ),
    ),
  );
  assert.deepEqual(result, [false, true, 403, false, 400, 409, true, 409]);
  assert.equal((await db.query('SELECT id FROM events WHERE tenant=$1', [p.tenant])).rowCount, 2);
});

test('observation watermarks use the latest fresh success per operation, managed retries stay ordered', async (t) => {
  const { hub, db } = await setup(t);
  const p = { ...agent(), managed: [] };
  const dead = event({ status: 'dead', errorCode: 'TIMEOUT', occurredAt: '2025-01-02T00:00:00Z' });
  const invoice = { ...dead, id: randomUUID(), operation: 'invoice' };
  await hub.ingest(p, dead);
  await hub.ingest(p, invoice);
  await Promise.all(
    [
      event(),
      event({ occurredAt: '2025-01-01T01:00:00Z' }),
      event({ operation: 'invoice', occurredAt: '2025-01-01T01:00:00Z' }),
    ].map((e) => hub.ingest(p, e)),
  );
  const faults = await db.query("SELECT id FROM latest WHERE tenant=$1 AND errorCode!=''", [p.tenant]);
  assert.deepEqual(faults.rows, [{ id: invoice.id }]);
  const managed = agent();
  const next = event({ ...dead, attempt: 2, status: 'delivered', errorCode: '' });
  await Promise.all([dead, event(), next].map((e) => hub.ingest(managed, e)));
  assert.equal(
    (await db.query('SELECT status FROM incidents WHERE tenant=$1', [managed.tenant])).rows[0].status,
    'resolved',
  );
});

test('overload refuses excess work, shutdown drains accepted writes and rejects new ones', async (t) => {
  const { hub, db } = await setup(t);
  const p = agent();
  const accepted = Promise.all(Array.from({ length: 257 }, () => hub.ingest(p, event())));
  await assert.rejects(hub.ingest(p, event()), { status: 503 });
  const closed = hub.close();
  await assert.rejects(hub.ingest(p, event()), { status: 503 });
  await closed;
  await accepted;
  assert.equal((await db.query('SELECT id FROM events WHERE tenant=$1', [p.tenant])).rowCount, 257);
});

test('queue expiry never applies a rejected observation later', async (t) => {
  const { hub, db } = await setup(t);
  const p = agent(),
    first = event(),
    expired = event();
  await db.query('SELECT pg_advisory_lock(1836020857, hashtext($1))', [p.tenant]);
  const inFlight = hub.ingest(p, first);
  try {
    await assert.rejects(hub.ingest(p, expired), { status: 503, message: 'Hub busy' });
  } finally {
    await db.query('SELECT pg_advisory_unlock_all()');
  }
  await inFlight;
  assert.deepEqual((await db.query('SELECT id FROM events WHERE tenant=$1', [p.tenant])).rows, [
    { id: first.id },
  ]);
  assert.deepEqual(await hub.ingest(p, expired), { duplicate: false });
});

test('a fresh managed delivery leaves another message fault open until its retry', async (t) => {
  const { hub, db } = await setup(t);
  const p = agent();
  const first = event({ status: 'failed', errorCode: 'TIMEOUT' });
  const retry = { ...first, attempt: 2, status: 'delivered', errorCode: '' };
  await hub.ingest(p, first);
  await hub.ingest(p, event());
  const status = async () =>
    (await db.query('SELECT status FROM incidents WHERE tenant=$1', [p.tenant])).rows[0].status;
  assert.equal(await status(), 'open');
  await hub.ingest(p, retry);
  assert.equal(await status(), 'resolved');
  assert.deepEqual(await hub.ingest(p, first), { duplicate: true });
  await assert.rejects(hub.ingest(p, { ...first, durationMs: 3 }), { status: 409 });
  assert.equal(await status(), 'resolved');
});

test('lease clock is sampled after the tenant lock is granted', async (t) => {
  const { hub, db } = await setup(t);
  const p = agent(),
    operator = { ...p, role: 'operator' };
  await db.query('SELECT pg_advisory_lock(1836020857, hashtext($1))', [p.tenant]);
  const request = hub.request(operator, { type: 'pause', resourceId: 'erp' }, randomUUID());
  let before;
  try {
    for (let i = 0; i < 100; i++) {
      const { rows } = await db.query(
        `SELECT floor(extract(epoch from clock_timestamp()) * 1000) AS ms FROM pg_locks
        WHERE locktype='advisory' AND NOT granted AND classid=1836020857 AND objid=hashtext($1)::oid
        AND pg_backend_pid()=ANY(pg_blocking_pids(pid))`,
        [p.tenant],
      );
      if (rows.length) {
        await db.query('SELECT pg_sleep(0.02)');
        before = Number(
          (await db.query('SELECT floor(extract(epoch from clock_timestamp()) * 1000) AS ms')).rows[0].ms,
        );
        break;
      }
      await new Promise((resolve) => setTimeout(resolve, 10));
    }
  } finally {
    await db.query('SELECT pg_advisory_unlock_all()');
  }
  const result = await request;
  assert.ok(Date.parse(result.createdAt) >= before);
});
