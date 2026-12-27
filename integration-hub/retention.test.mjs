import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { DatabaseSync } from 'node:sqlite';
import { appendFileSync, mkdtempSync, rmSync, statSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { openHub } from './hub.mjs';
import { compact, snapshot } from './retention.mjs';

const user = (role, tenant = 'north') => ({
  tenant,
  role,
  actor: role,
  integrationId: 'erp',
  managed: ['erp'],
  integrations: [{ id: 'erp', sloMs: 200 }],
});
const agent = user('agent'),
  viewer = user('viewer'),
  operator = user('operator');
const approver = user('approver'),
  worker = user('worker');
const preview = { tenant: 'north', keepDays: 30 };
const apply = { ...preview, apply: true };
const old = '2020-04-04T20:20:20Z';
const event = (status = 'delivered', extra = {}) => ({
  id: randomUUID(),
  integrationId: 'erp',
  operation: 'charge',
  attempt: 1,
  correlationId: randomUUID(),
  traceId: randomUUID(),
  status,
  durationMs: 124,
  errorCode: ['failed', 'dead'].includes(status) ? 'TIMEOUT' : '',
  occurredAt: old,
  ...extra,
});
const delivered = (e) => ({ ...e, attempt: 2, status: 'delivered', errorCode: '' });

function fixture(t) {
  const dir = mkdtempSync(join(tmpdir(), 'hub-retention-'));
  const file = join(dir, 'hub.sqlite');
  const hub = openHub(file);
  const db = new DatabaseSync(file);
  t.after(() => {
    db.close();
    hub.close();
    rmSync(dir, { recursive: true, force: true });
  });
  return { dir, file, hub, db };
}

test('dry run, bounded cleanup, exact and conflicting replays after restart and tenant isolation', (t) => {
  const { hub, db, file } = fixture(t);
  const e = event('failed');
  hub.ingest(agent, e);
  hub.ingest(agent, delivered(e));
  hub.ingest(user('agent', 'south'), deliveredFirst(e));
  assert.equal(compact(db, preview).attempts, 2);
  assert.equal(hub.state(viewer).messages.length, 2);
  assert.equal(db.prepare('SELECT count(*) n FROM retention_runs').get().n, 0);
  assert.equal(compact(db, { ...apply, limit: 1 }).attempts, 1);
  assert.equal(hub.state(viewer).messages.length, 1);
  assert.equal(hub.ingest(agent, e).duplicate, true);
  assert.equal(hub.ingest(agent, delivered(e)).duplicate, true);
  const { runId } = compact(db, apply);
  assert.equal(
    db.prepare('SELECT attempts FROM retention_runs WHERE tenant=? AND id=?').get('north', runId).attempts,
    1,
  );
  assert.equal(compact(db, apply).attempts, 0);
  assert.equal(db.prepare('SELECT count(*) n FROM retention_runs').get().n, 2);
  assert.equal(hub.state(user('viewer', 'south')).messages.length, 1);
  assert.equal(db.prepare('SELECT count(*) n FROM latest WHERE tenant=?').get('north').n, 0);
  const restarted = openHub(file);
  try {
    assert.equal(restarted.ingest(agent, e).duplicate, true);
    assert.equal(restarted.ingest(agent, delivered(e)).duplicate, true);
    for (const extra of [{ durationMs: 999 }, { attempt: 3 }]) {
      assert.throws(() => restarted.ingest(agent, { ...e, ...extra }), { status: 409 });
    }
    assert.equal(restarted.state(viewer).messages.length, 0);
  } finally {
    restarted.close();
  }
});

function deliveredFirst(e) {
  return { ...delivered(e), attempt: 1 };
}

test('nonterminal observations, pending, open faults and IDs with recent attempts remain intact', (t) => {
  const { hub, db } = fixture(t);
  const monitor = { ...agent, managed: [] };
  const recovered = event('failed');
  hub.ingest(monitor, recovered);
  hub.ingest(monitor, event('delivered', { occurredAt: '2020-05-01T10:00:00Z' }));
  assert.equal(hub.state(viewer).incidents[0].status, 'resolved');
  const fresh = event('failed');
  hub.ingest(agent, fresh);
  hub.ingest(agent, { ...delivered(fresh), occurredAt: new Date().toISOString() });
  hub.ingest(agent, event('dead'));
  hub.ingest(agent, event('pending'));
  const before = hub.state(viewer);
  assert.equal(compact(db, apply).attempts, 1);
  const after = hub.state(viewer);
  assert.equal(after.messages.length, 5);
  assert.deepEqual(after.incidents, before.incidents);
  assert.deepEqual(after.integrations, before.integrations);
  assert.equal(hub.ingest(monitor, delivered(recovered)).duplicate, false);
});

test('outstanding retries survive independent delivery until resolved, then keep receipts, keys and audit', (t) => {
  for (const state of ['requested', 'approved', 'running']) {
    const { hub, db } = fixture(t);
    const e = event('dead');
    hub.ingest(agent, e);
    const input = { type: 'retry', resourceId: e.id },
      key = randomUUID();
    const action = hub.request(operator, input, key);
    if (state !== 'requested') hub.decide(approver, action.id, true);
    const lease = state === 'running' ? hub.claim(worker).lease : undefined;
    hub.ingest(agent, delivered(e));
    assert.equal(compact(db, apply).attempts, 0);
    const receipt = { lease, ok: true, durationMs: 42, errorCode: '' };
    if (state === 'requested') hub.decide(approver, action.id, false);
    if (state === 'approved') assert.equal(hub.claim(worker), null);
    if (state === 'running') hub.finish(worker, action.id, receipt);
    const before = hub.state(viewer);
    assert.equal(compact(db, apply).attempts, 2);
    assert.equal(hub.request(operator, input, key).id, action.id);
    assert.throws(() => hub.request(operator, { ...input, resourceId: randomUUID() }, key), { status: 409 });
    if (lease) assert.equal(hub.finish(worker, action.id, receipt).status, 'completed');
    assert.deepEqual(hub.state(viewer).audit, before.audit);
    assert.deepEqual(hub.state(viewer).actions, before.actions);
  }
});

test('invalid policies and maintenance failure leave the whole batch untouched', (t) => {
  const { hub, db } = fixture(t);
  hub.ingest(agent, event());
  hub.ingest(agent, event());
  for (const bad of [
    { tenant: '*' },
    { keepDays: 0 },
    { keepDays: 0.1 },
    { apply: 'true' },
    { limit: 0 },
    { limit: 1001 },
    { unknown: true },
  ]) {
    assert.throws(() => compact(db, { ...apply, ...bad }));
  }
  db.exec("CREATE TRIGGER reject_run BEFORE INSERT ON retention_runs BEGIN SELECT RAISE(ABORT,'test'); END");
  assert.throws(() => compact(db, apply), /test/);
  assert.equal(db.isTransaction, false);
  assert.equal(hub.state(viewer).messages.length, 2);
  assert.equal(db.prepare('SELECT count(*) n FROM event_fingerprints').get().n, 0);
});

function command(expected, ...args) {
  const script = fileURLToPath(new URL('./retention.mjs', import.meta.url));
  const result = spawnSync(process.execPath, [script, ...args], { encoding: 'utf8', timeout: 10000 });
  assert.equal(result.status, expected, result.stderr);
  return expected ? result.stderr : JSON.parse(result.stdout);
}

test('operator CLI snapshots live WAL, restores a fresh copy and refuses damaged or existing targets', (t) => {
  const { hub, dir, file } = fixture(t);
  const snapshot = join(dir, 'backup'),
    target = join(dir, 'restored');
  const e = event(),
    dead = event('dead');
  hub.ingest(agent, e);
  hub.ingest(agent, dead);
  const input = { type: 'retry', resourceId: dead.id },
    key = randomUUID();
  const action = hub.request(operator, input, key);
  const flags = ['compact', file, '--tenant', 'north', '--keep-days', '30'];
  assert.equal(command(0, ...flags).attempts, 1);
  command(1, ...flags, '--tenant', 'south', '--apply');
  command(1, ...flags, '--apply=false');
  assert.equal(hub.state(viewer).messages.length, 2);
  assert.equal(command(0, ...flags, '--apply').attempts, 1);
  command(0, 'snapshot', file, snapshot);
  assert.match(command(1, 'snapshot', file, snapshot), /Destination already exists/);
  hub.decide(approver, action.id, false);
  command(1, 'restore', snapshot, dir);
  command(0, 'restore', snapshot, target);
  if (process.platform !== 'win32') assert.equal(statSync(target).mode & 0o077, 0);
  const restored = openHub(join(target, 'hub.sqlite'));
  try {
    assert.equal(restored.ingest(agent, e).duplicate, true);
    assert.equal(restored.request(operator, input, key).status, 'requested');
    assert.equal(restored.state(viewer).audit.length, 1);
    assert.equal(hub.state(viewer).actions[0].status, 'rejected');
  } finally {
    restored.close();
  }
  appendFileSync(join(snapshot, 'hub.sqlite'), 'broken');
  assert.match(command(1, 'restore', snapshot, join(dir, 'damaged')), /checksum mismatch/);
});

test('multi-step WAL snapshot stays at its first read despite commits from another process', async (t) => {
  const { hub, db, file, dir } = fixture(t);
  const target = join(dir, 'online');
  hub.ingest(agent, event());
  assert.equal(db.prepare('PRAGMA journal_mode').get().journal_mode, 'wal');
  db.exec('CREATE TABLE padding(value BLOB)');
  db.prepare('INSERT INTO padding VALUES(zeroblob(?))').run(
    db.prepare('PRAGMA page_size').get().page_size * 600,
  );
  const remaining = [];
  const writers = [];
  // Interleave commits deterministically between steps. Bound the writer count so a
  // regression reports failed progress rather than looping forever in the test.
  await snapshot(file, target, ({ remainingPages }) => {
    remaining.push(remainingPages);
    if (writers.length >= 3) return;
    const script = `
      import { openHub } from ${JSON.stringify(new URL('./hub.mjs', import.meta.url).href)};
      const hub = openHub(process.argv[1]);
      hub.ingest(JSON.parse(process.argv[2]), JSON.parse(process.argv[3]));
      hub.close();
    `;
    writers.push(
      spawnSync(
        process.execPath,
        ['--input-type=module', '--eval', script, file, JSON.stringify(agent), JSON.stringify(event())],
        { timeout: 5000, encoding: 'utf8' },
      ),
    );
  });
  assert.equal(writers.length, 3);
  for (const writer of writers) assert.equal(writer.status, 0, writer.stderr);
  assert.ok(remaining.every((pages, i) => !i || pages < remaining[i - 1]));
  assert.equal(hub.state(viewer).messages.length, 4);
  const copy = new DatabaseSync(join(target, 'hub.sqlite'), { readOnly: true });
  try {
    assert.equal(copy.prepare('SELECT count(*) n FROM events').get().n, 1);
  } finally {
    copy.close();
  }
});

test('same data replayed by an old writer can expire again, conflicting data fails closed', (t) => {
  const { hub, db, file } = fixture(t);
  const e = event();
  assert.throws(() => hub.ingest(agent, { ...e, occurredAt: '2020-04-04T20:20:20+01:00' }), { status: 400 });
  hub.ingest(agent, e);
  db.exec('CREATE TEMP TABLE saved AS SELECT * FROM events; CREATE TEMP TABLE state AS SELECT * FROM latest');
  assert.equal(compact(db, apply).attempts, 1);
  const reinsert = () =>
    db.exec('INSERT INTO events SELECT * FROM saved; INSERT INTO latest SELECT * FROM state');
  reinsert();
  assert.equal(compact(db, apply).attempts, 1);
  reinsert();
  db.exec("UPDATE events SET data=json_set(data,'$.durationMs',100)");
  assert.match(
    command(1, 'compact', file, '--tenant', 'north', '--keep-days', '30', '--apply'),
    /fingerprint mismatch/,
  );
  assert.equal(hub.state(viewer).messages.length, 1);
});
