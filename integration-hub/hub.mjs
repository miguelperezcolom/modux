import { exposition } from './metrics.mjs';
import { DatabaseSync } from 'node:sqlite';
import { createHash, randomUUID } from 'node:crypto';

export class Problem extends Error {
  constructor(status, text) {
    super(text);
    this.status = status;
  }
}
export function check(value, status = 400, message = 'Invalid request') {
  if (!value) throw new Problem(status, message);
}
export function fields(input, keys) {
  check(input && typeof input === 'object' && !Array.isArray(input));
  check(Object.keys(input).length === keys.length && keys.every((k) => Object.hasOwn(input, k)));
}
export const identifier = (v) => typeof v === 'string' && /^[A-Za-z][A-Za-z0-9_.-]{0,119}$/.test(v);
const opaque = (v) =>
  typeof v === 'string' && /^(?:[0-9a-f]{16,64}|[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})$/.test(v);
const codes = ['TIMEOUT', 'UPSTREAM_5XX', 'UPSTREAM_4XX', 'TRANSPORT', 'REJECTED', 'UNKNOWN'];
const failed = (e) => ['failed', 'dead'].includes(e.status);
const allowed = (p, role) => check(p.role === role, 403, 'Role required: ' + role);
const conflict = (ok, reason = 'Operation no longer applicable') => check(ok, 409, reason);
const found = (row) => {
  check(row, 404, 'Not found');
  return row;
};

function validate(e, nowMs) {
  fields(e, [
    'id',
    'integrationId',
    'operation',
    'correlationId',
    'traceId',
    'status',
    'attempt',
    'durationMs',
    'errorCode',
    'occurredAt',
  ]);
  check([e.id, e.correlationId, e.traceId].every(opaque) && identifier(e.operation));
  check(['delivered', 'failed', 'pending', 'dead'].includes(e.status));
  check(failed(e) ? codes.includes(e.errorCode) : e.errorCode === '');
  check(Number.isInteger(e.attempt) && e.attempt >= 1 && e.attempt <= 1000000);
  check(Number.isInteger(e.durationMs) && e.durationMs >= 0 && e.durationMs <= 86400000);
  check(
    typeof e.occurredAt === 'string' &&
      /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z$/.test(e.occurredAt) &&
      Date.parse(e.occurredAt) <= nowMs + 60000,
  );
}

export function prepareEvent(p, input, nowMs) {
  allowed(p, 'agent');
  validate(input, nowMs);
  const t = p.tenant,
    g = p.integrationId;
  check(input.integrationId === g, 403, 'Wrong integration');
  const e = Object.fromEntries(
    Object.keys(input)
      .sort()
      .map((k) => [k, input[k]]),
  );
  const data = JSON.stringify(e);
  return { t, g, e, data, at: new Date(e.occurredAt).toISOString() };
}

// Once the full observation expires, keep the same retry contract for its canonical JSON.
export const fingerprint = (data) => createHash('sha256').update(data).digest('hex');

export function openHub(path) {
  const db = new DatabaseSync(path);
  db.exec(`
 PRAGMA busy_timeout=3000;
 PRAGMA journal_mode=WAL;
 CREATE TABLE IF NOT EXISTS events(tenant TEXT,id TEXT,attempt INTEGER,integrationId TEXT,occurredAt TEXT,data TEXT,PRIMARY KEY(tenant,id,attempt));
 CREATE TABLE IF NOT EXISTS event_fingerprints(tenant TEXT,id TEXT,attempt INTEGER,digest TEXT NOT NULL,PRIMARY KEY(tenant,id,attempt)) WITHOUT ROWID;
 CREATE TABLE IF NOT EXISTS retention_runs(tenant TEXT,id TEXT,at TEXT,cutoff TEXT,attempts INTEGER,PRIMARY KEY(tenant,id));
 CREATE INDEX IF NOT EXISTS event_history ON events(tenant,id,occurredAt);
 CREATE INDEX IF NOT EXISTS recent ON events(tenant,occurredAt);
 CREATE INDEX IF NOT EXISTS by_gateway ON events(tenant,integrationId,occurredAt);
 CREATE TABLE IF NOT EXISTS latest(tenant TEXT,id TEXT,integrationId TEXT,status TEXT,errorCode TEXT,data TEXT,PRIMARY KEY(tenant,id));
 CREATE INDEX IF NOT EXISTS unresolved ON latest(tenant,integrationId,status,errorCode);
 CREATE INDEX IF NOT EXISTS active_faults ON latest(tenant,integrationId,errorCode) WHERE errorCode!='';
 CREATE TABLE IF NOT EXISTS incidents(tenant TEXT,id TEXT,integrationId TEXT,errorCode TEXT,status TEXT,assignee TEXT,openedAt TEXT,PRIMARY KEY(tenant,id));
 CREATE UNIQUE INDEX IF NOT EXISTS open_issue ON incidents(tenant,integrationId,errorCode) WHERE status!='resolved';
 CREATE TABLE IF NOT EXISTS controls(tenant TEXT,id TEXT,paused INTEGER,PRIMARY KEY(tenant,id));
 CREATE TABLE IF NOT EXISTS actions(tenant TEXT,id TEXT,integrationId TEXT,type TEXT,resourceId TEXT,attempt INTEGER,status TEXT,actor TEXT,approver TEXT,createdAt TEXT,requestKey TEXT,lease TEXT DEFAULT '',expires INTEGER DEFAULT 0,receipt TEXT DEFAULT '',PRIMARY KEY(tenant,id),UNIQUE(tenant,actor,requestKey));
 CREATE INDEX IF NOT EXISTS active_retries ON actions(tenant,resourceId) WHERE type='retry' AND status IN ('requested','approved','running');
 CREATE TABLE IF NOT EXISTS recovery(tenant TEXT,integrationId TEXT,operation TEXT,watermark TEXT,PRIMARY KEY(tenant,integrationId,operation));
 CREATE TABLE IF NOT EXISTS audit(seq INTEGER PRIMARY KEY,tenant TEXT,actionId TEXT,status TEXT,actor TEXT,at TEXT);
 `);

  const hub = operations((method, args) => {
    db.exec('BEGIN IMMEDIATE');
    try {
      const flow = transactions(Date.now())[method](...args);
      let step = flow.next();
      while (!step.done) {
        const { kind, sql, params } = step.value;
        step = flow.next(db.prepare(sql)[kind](...params));
      }
      db.exec('COMMIT');
      return step.value;
    } catch (e) {
      db.exec('ROLLBACK');
      throw e;
    }
  });
  return { ...hub, ready: () => db.prepare('SELECT 1').get(), close: () => db.close() };
}

// Each transaction yields parameterized queries. SQLite can execute the same state
// machine synchronously that a PostgreSQL connection drives asynchronously.
export function operations(execute) {
  return Object.fromEntries(
    ['state', 'metrics', 'ingest', 'request', 'decide', 'claim', 'finish'].map((method) => [
      method,
      (...args) => execute(method, args),
    ]),
  );
}
const query =
  (kind) =>
  (sql, ...params) => ({ kind, sql, params });
const one = query('get'),
  all = query('all'),
  run = query('run');
export function transactions(nowMs) {
  function* last(t, id) {
    return JSON.parse(found(yield one('SELECT data FROM latest WHERE tenant=? AND id=?', t, id)).data);
  }
  function* paused(t, id) {
    return !!(yield one('SELECT paused FROM controls WHERE tenant=? AND id=?', t, id))?.paused;
  }
  function* action(t, id) {
    return found(yield one('SELECT * FROM actions WHERE tenant=? AND id=?', t, id));
  }
  const visible = ({ id, type, resourceId, status, actor, approver, createdAt, integrationId }) => ({
    id,
    type,
    resourceId,
    status,
    actor,
    approver,
    createdAt,
    integrationId,
  });
  function* record(p, id) {
    const a = yield* action(p.tenant, id);
    yield run(
      'INSERT INTO audit(tenant,actionId,status,actor,at) VALUES(?,?,?,?,?)',
      p.tenant,
      id,
      a.status,
      p.actor,
      new Date(nowMs).toISOString(),
    );
    return visible(a);
  }
  function* ingest(p, input) {
    const { t, g, e, data, at } = prepareEvent(p, input, nowMs);
    // Look up immutable retry evidence and the previous attempt together.
    const { existing, expired, previous } = yield one(
      `SELECT
        (SELECT data FROM events WHERE tenant=? AND id=? AND attempt=?) AS existing,
        (SELECT digest FROM event_fingerprints WHERE tenant=? AND id=? AND attempt=?) AS expired,
        (SELECT data FROM latest WHERE tenant=? AND id=?) AS previous`,
      t,
      e.id,
      e.attempt,
      t,
      e.id,
      e.attempt,
      t,
      e.id,
    );
    if (existing != null || expired != null) {
      conflict(
        existing != null ? existing === data : expired === fingerprint(data),
        'Different event for this attempt',
      );
      return { duplicate: true };
    }
    const prev = previous && JSON.parse(previous);
    if (prev)
      conflict(
        prev.integrationId === g &&
          prev.operation === e.operation &&
          prev.correlationId === e.correlationId &&
          e.attempt === prev.attempt + 1 &&
          prev.status !== 'delivered',
        'Unexpected attempt',
      );
    else conflict(e.attempt === 1, 'First attempt must be 1');
    yield run(
      'INSERT INTO events(tenant,id,attempt,integrationId,occurredAt,data) VALUES(?,?,?,?,?,?)',
      t,
      e.id,
      e.attempt,
      g,
      at,
      data,
    );
    // Keep an active fault separate from the immutable observation. For managed
    // messages a pending attempt does not provide evidence of a successful delivery.
    const observation = !p.managed.includes(g);

    let fault =
      e.status === 'pending'
        ? (yield one('SELECT errorCode FROM latest WHERE tenant=? AND id=?', t, e.id))?.errorCode || ''
        : e.errorCode;
    if (observation && e.status === 'delivered') yield* recover(t, g, e.operation, at);
    if (observation && fault) {
      const recovery = yield one(
        'SELECT watermark FROM recovery WHERE tenant=? AND integrationId=? AND operation=?',
        t,
        g,
        e.operation,
      );
      if (recovery && recovery.watermark > at) fault = '';
    }
    yield run(
      'INSERT INTO latest VALUES(?,?,?,?,?,?) ON CONFLICT(tenant,id) DO UPDATE SET integrationId=excluded.integrationId,status=excluded.status,errorCode=excluded.errorCode,data=excluded.data',
      t,
      e.id,
      g,
      e.status,
      fault,
      data,
    );
    if (fault)
      yield run(
        "INSERT INTO incidents VALUES(?,?,?,?,'open','',?) ON CONFLICT DO NOTHING",
        t,
        randomUUID(),
        g,
        fault,
        new Date(nowMs).toISOString(),
      );
    yield* resolveIncidents(t, g);
    return { duplicate: false };
  }
  function* recover(t, g, operation, at) {
    yield run(
      'INSERT INTO recovery VALUES(?,?,?,?) ON CONFLICT(tenant,integrationId,operation) DO UPDATE SET watermark=excluded.watermark WHERE recovery.watermark < excluded.watermark',
      t,
      g,
      operation,
      at,
    );
    yield run(
      `UPDATE latest SET errorCode='' WHERE tenant=? AND integrationId=? AND errorCode!=''
        AND (data ->> 'operation')=? AND (SELECT occurredAt FROM events e WHERE e.tenant=latest.tenant AND e.id=latest.id ORDER BY attempt DESC LIMIT 1)<=?`,
      t,
      g,
      operation,
      at,
    );
  }
  function* resolveIncidents(t, g) {
    yield run(
      `UPDATE incidents SET status='resolved' WHERE tenant=? AND integrationId=? AND status!='resolved'
       AND NOT EXISTS (SELECT 1 FROM latest l WHERE l.tenant=incidents.tenant AND l.integrationId=incidents.integrationId AND l.errorCode!='' AND l.errorCode=incidents.errorCode)`,
      t,
      g,
    );
  }
  function* current(t, a) {
    if (a.type === 'retry') {
      const e = yield* last(t, a.resourceId);
      return (
        failed(e) && e.attempt < 1000000 && a.attempt === e.attempt && !(yield* paused(t, a.integrationId))
      );
    }
    return (yield* paused(t, a.integrationId)) === (a.type === 'resume');
  }
  function* request(p, input, key) {
    allowed(p, 'operator');
    fields(input, ['type', 'resourceId']);
    check(opaque(key));
    const { tenant: t, actor } = p,
      { type, resourceId: r } = input;
    check(['retry', 'pause', 'resume', 'acknowledge'].includes(type) && (opaque(r) || identifier(r)));
    const old = yield one('SELECT * FROM actions WHERE tenant=? AND actor=? AND requestKey=?', t, actor, key);
    if (old) {
      conflict(old.resourceId === r && old.type === type, 'Key already used');
      return visible(old);
    }
    const id = randomUUID(),
      ack = type === 'acknowledge';
    let g = r,
      attempt = 0;
    if (ack) {
      g = found(yield one('SELECT integrationId FROM incidents WHERE tenant=? AND id=?', t, r)).integrationId;
      conflict(
        (yield run(
          "UPDATE incidents SET status='acknowledged',assignee=? WHERE tenant=? AND id=? AND status='open'",
          actor,
          t,
          r,
        )).changes,
      );
    } else {
      if (type === 'retry') {
        const e = yield* last(t, r);
        g = e.integrationId;
        attempt = e.attempt;
      }
      check(p.managed.includes(g), 409, 'No control worker configured');
      conflict(yield* current(t, { type, resourceId: r, attempt, integrationId: g }));
      const pending = yield one(
        "SELECT id FROM actions WHERE tenant=? AND integrationId=? AND status IN ('requested','approved','running') AND (type!='retry' OR (?='retry' AND resourceId=?))",
        t,
        g,
        type,
        r,
      );
      conflict(!pending, 'Conflicting operation already queued');
    }
    yield run(
      'INSERT INTO actions(tenant,id,integrationId,type,resourceId,attempt,status,actor,approver,createdAt,requestKey) VALUES(?,?,?,?,?,?,?,?,?,?,?)',
      t,
      id,
      g,
      type,
      r,
      attempt,
      ack ? 'completed' : 'requested',
      actor,
      '',
      new Date(nowMs).toISOString(),
      key,
    );
    return yield* record(p, id);
  }
  function* decide(p, id, approve) {
    allowed(p, 'approver');
    const a = yield* action(p.tenant, id);
    check(a.actor !== p.actor, 403, 'A second person must decide');
    if (a.approver === p.actor && (a.status === 'rejected') === !approve) return visible(a);
    conflict(a.status === 'requested');
    if (approve && a.type === 'retry')
      conflict(!(yield* paused(p.tenant, a.integrationId)), 'Resume before approving a retry');
    const status = !approve ? 'rejected' : (yield* current(p.tenant, a)) ? 'approved' : 'failed';
    yield run(
      'UPDATE actions SET status=?,approver=? WHERE tenant=? AND id=?',
      status,
      p.actor,
      p.tenant,
      id,
    );
    return yield* record(p, id);
  }
  function* claim(p) {
    allowed(p, 'worker');
    const t = p.tenant;
    const a = yield one(
      "SELECT * FROM actions WHERE tenant=? AND integrationId=? AND (status='approved' OR (status='running' AND expires<=?)) AND (type!='retry' OR ?=0) ORDER BY type='retry',createdAt LIMIT 1",
      t,
      p.integrationId,
      nowMs,
      Number(yield* paused(t, p.integrationId)),
    );
    if (!a) return null;
    // Re-deliver expired leases with the same action id. The adapter must deduplicate effects.
    if (!(yield* current(t, a))) {
      yield run("UPDATE actions SET status='failed' WHERE tenant=? AND id=?", t, a.id);
      yield* record(p, a.id);
      return null;
    }
    const lease = randomUUID();
    yield run(
      "UPDATE actions SET status='running',lease=?,expires=? WHERE tenant=? AND id=?",
      lease,
      nowMs + 60000,
      t,
      a.id,
    );
    return { ...(yield* record(p, a.id)), lease, attempt: a.attempt };
  }
  function* finish(p, id, body) {
    allowed(p, 'worker');
    fields(body, ['lease', 'ok', 'durationMs', 'errorCode']);
    const { lease, ok, durationMs, errorCode } = body;
    check(
      opaque(lease) &&
        typeof ok === 'boolean' &&
        Number.isInteger(durationMs) &&
        durationMs >= 0 &&
        durationMs <= 86400000 &&
        (ok ? errorCode === '' : codes.includes(errorCode)),
    );
    const t = p.tenant,
      a = yield* action(t, id);
    check(a.integrationId === p.integrationId, 403, 'Wrong integration');
    const receipt = JSON.stringify([lease, ok, durationMs, errorCode]);
    if (a.receipt === receipt) return visible(a);
    conflict(a.status === 'running' && a.lease === lease, 'Stale lease');
    if (a.type === 'retry') {
      const e = yield* last(t, a.resourceId);
      // A newer independent observation always wins.
      if (e.attempt === a.attempt)
        yield* ingest(
          { ...p, role: 'agent' },
          {
            ...e,
            attempt: e.attempt + 1,
            occurredAt: new Date(nowMs).toISOString(),
            durationMs,
            errorCode,
            status: ok ? 'delivered' : 'dead',
          },
        );
    } else if (ok)
      yield run(
        'INSERT INTO controls VALUES(?,?,?) ON CONFLICT(tenant,id) DO UPDATE SET paused=excluded.paused',
        t,
        a.integrationId,
        Number(a.type === 'pause'),
      );
    yield run(
      'UPDATE actions SET status=?,receipt=? WHERE tenant=? AND id=?',
      ok ? 'completed' : 'failed',
      receipt,
      t,
      id,
    );
    return yield* record(p, id);
  }
  function* snapshot(p, scrape) {
    const t = p.tenant;
    const now = new Date(nowMs).toISOString(),
      since = new Date(nowMs - 3600000).toISOString();
    const integrations = [];
    for (const policy of p.integrations) {
      const g = policy.id;
      const { volume, errors } = yield one(
        "SELECT count(*) volume,count(*) FILTER(WHERE (data ->> 'status') IN ('dead','failed')) errors FROM events WHERE tenant=? AND integrationId=? AND occurredAt>=?",
        t,
        g,
        since,
      );
      const errorRate = volume ? errors / volume : 0;
      const { pending, failures } = yield one(
        "SELECT count(*) FILTER(WHERE ?=1 OR status='pending') pending,count(*) FILTER(WHERE errorCode!='') failures FROM latest WHERE tenant=? AND integrationId=? AND status!='delivered'",
        Number(p.managed.includes(g)),
        t,
        g,
      );
      const p95Ms = volume
        ? (yield one(
            "SELECT CAST(data ->> 'durationMs' AS INTEGER) ms FROM events WHERE tenant=? AND integrationId=? AND occurredAt>=? ORDER BY ms LIMIT 1 OFFSET ?",
            t,
            g,
            since,
            Math.ceil(volume * 0.95) - 1,
          )).ms
        : 0;
      const stopped = yield* paused(t, g);
      const status = stopped
        ? 'paused'
        : failures && (volume ? errorRate >= 0.5 : p.managed.includes(g))
          ? 'critical'
          : failures || p95Ms > policy.sloMs || errorRate > 0.05
            ? 'degraded'
            : volume || pending
              ? 'healthy'
              : 'idle';
      integrations.push({
        ...policy,
        ...(scrape ? { failures } : {}),
        managed: p.managed.includes(g),
        paused: stopped,
        p95Ms,
        errorRate,
        volume,
        pending,
        status,
      });
    }
    return { integrations, now };
  }
  function* metrics(p) {
    allowed(p, 'metrics');
    return exposition((yield* snapshot(p, true)).integrations);
  }
  function* state(p) {
    check(['viewer', 'operator', 'approver'].includes(p.role), 403, 'Console role required');
    const { tenant: t, role, actor } = p;
    const { integrations, now } = yield* snapshot(p, false);
    const messages = (yield all(
      'SELECT data FROM events WHERE tenant=? ORDER BY occurredAt DESC,rowid DESC LIMIT 500',
      t,
    )).map((r) => JSON.parse(r.data));
    const incidents = yield all(
      `SELECT id,integrationId,errorCode,status,assignee,openedAt,
   CASE WHEN i.status='resolved' THEN 0 ELSE (SELECT count(*) FROM latest l WHERE l.tenant=i.tenant AND l.integrationId=i.integrationId AND l.errorCode!='' AND l.errorCode=i.errorCode) END AS count
   FROM incidents i WHERE tenant=? ORDER BY status='resolved',openedAt DESC LIMIT 500`,
      t,
    );
    const actions = (yield all(
      "SELECT * FROM actions WHERE tenant=? ORDER BY status IN ('completed','rejected','failed'),createdAt DESC LIMIT 500",
      t,
    )).map(visible);
    const audit = yield all(
      'SELECT seq,actionId,status,actor,at FROM audit WHERE tenant=? ORDER BY seq DESC LIMIT 500',
      t,
    );
    return { tenant: t, role, actor, now, integrations, messages, incidents, actions, audit };
  }
  return { state, metrics, ingest, request, decide, claim, finish, recover, resolveIncidents };
}
