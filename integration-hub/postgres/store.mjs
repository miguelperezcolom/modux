import { submissions } from './ingest.mjs';
import { randomUUID } from 'node:crypto';
import { retentionPlan } from '../retention.mjs';
import { readFileSync } from 'node:fs';
import { Pool, types } from 'pg';
import { operations, transactions, Problem, identifier, fingerprint } from '../hub.mjs';

const schema = readFileSync(new URL('./schema.sql', import.meta.url), 'utf8');
const columns = new Map(
  [
    'integrationId',
    'resourceId',
    'createdAt',
    'requestKey',
    'openedAt',
    'errorCode',
    'actionId',
    'occurredAt',
  ].map((name) => [name.toLowerCase(), name]),
);
const parsers = {
  getTypeParser(oid, format) {
    // Hub deduplication compares the canonical string, including key order.
    if (oid === types.builtins.JSON) return (value) => value;
    if (oid === types.builtins.INT8)
      return (value) => {
        const n = Number(value);
        if (!Number.isSafeInteger(n)) throw new RangeError('Outside safe integer range');
        return n;
      };
    return types.getTypeParser(oid, format);
  },
};

async function execute(client, { kind, sql, params }) {
  let index = 0;
  const result = await client.query(
    sql.replaceAll('?', () => '$' + ++index),
    params,
  );
  if (kind === 'run') return { changes: result.rowCount };
  const rows = result.rows.map((row) =>
    Object.fromEntries(Object.entries(row).map(([k, v]) => [columns.get(k) ?? k, v])),
  );
  return kind === 'get' ? rows[0] : rows;
}

export async function openPostgres({
  migrate = false,
  maintenance = false,
  max = 8,
  queryTimeout = 12000,
  port,
} = {}) {
  // Standard PG* settings. Do not silently downgrade an unavailable shared store to SQLite.
  const settings = {
    port,
    query_timeout: queryTimeout,
    keepAlive: true,
    keepAliveInitialDelayMillis: 5000,
    max,
    connectionTimeoutMillis: 3000,
    statement_timeout: 10000,
    idle_in_transaction_session_timeout: 15000,
    lock_timeout: 5000,
    types: parsers,
    application_name: 'modux-integration-hub',
  };
  const pool = new Pool(settings);
  const probe = new Pool({ ...settings, max: 1, query_timeout: Math.min(2000, queryTimeout) });
  let closed;
  const close = () => (closed ??= Promise.all([probe.end(), pool.end()]));
  for (const connections of [pool, probe])
    connections.on('error', () => console.error('Hub database connection lost'));
  async function transaction(fn, connections = pool) {
    const client = await connections.connect();
    let discard = false;
    const lost = () => {
      discard = true;
    };
    client.on('error', lost);
    try {
      // A stale writer endpoint can still serve successful reads. Discard its
      // socket so the next request can follow the updated writer route.
      const [, mode] = await client.query('BEGIN ISOLATION LEVEL READ COMMITTED; SHOW transaction_read_only');
      if (mode.rows[0].transaction_read_only !== 'off') throw new Error('Writer required');
      const result = await fn(client);
      await client.query('COMMIT');
      return result;
    } catch (error) {
      // A transport failure can make even ROLLBACK hang. Destroying the
      // connection aborts an open transaction. Only reuse known-good sessions.
      if (!(error instanceof Problem)) discard = true;
      if (!discard) {
        try {
          await client.query('ROLLBACK');
        } catch {
          discard = true;
        }
      }
      throw error;
    } finally {
      client.removeListener('error', lost);
      client.release(discard);
    }
  }
  async function ready() {
    await transaction(async (client) => {
      const { rows } = await client.query(
        `
        SELECT version FROM hub_schema WHERE singleton AND version=1
        AND NOT EXISTS (
          SELECT 1 FROM unnest(ARRAY['actions','event_fingerprints','events','incidents',
            'controls','recovery','latest','audit','retention_runs']) AS required(name)
          WHERE NOT has_table_privilege(name,'SELECT'))
        AND ($1 OR (
          has_sequence_privilege('audit_seq_seq','USAGE') AND has_sequence_privilege('events_rowid_seq','USAGE')
          AND has_table_privilege('audit','INSERT') AND has_table_privilege('events','INSERT')
          AND NOT EXISTS (
            SELECT 1 FROM unnest(ARRAY['actions','incidents','controls','recovery','latest']) AS operational(name)
            WHERE NOT has_table_privilege(name,'INSERT') OR NOT has_table_privilege(name,'UPDATE'))
        ))`,
        [maintenance],
      );
      if (!rows.length) throw Error('Hub schema or role not ready');
    }, probe);
  }
  try {
    if (migrate)
      await transaction(async (client) => {
        await client.query('SELECT pg_advisory_xact_lock(1836020856, 1)');
        await client.query(schema);
      });
    await ready();
  } catch (error) {
    await close();
    throw error;
  }
  async function scoped(tenant, read, fn) {
    if (!identifier(tenant)) throw new Problem(400, 'Invalid tenant');
    try {
      return await transaction(async (client) => {
        // Materialize the lock before sampling the lease clock. Read tenant
        // state only in subsequent statements with a fresh READ COMMITTED snapshot.
        const { rows } = read
          ? (
              await client.query(
                'SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY; SELECT floor(extract(epoch from clock_timestamp()) * 1000)::bigint AS ms',
              )
            )[1]
          : await client.query(
              `WITH locked AS MATERIALIZED (
                 SELECT pg_advisory_xact_lock(1836020857, hashtext($1))
               )
               SELECT floor(extract(epoch from clock_timestamp()) * 1000)::bigint AS ms FROM locked`,
              [tenant],
            );
        return fn(client, rows[0].ms);
      });
    } catch (error) {
      if (error instanceof Problem) throw error;
      console.error('Hub transaction unavailable', /^[0-9A-Z]{5}$/.test(error.code) ? error.code : 'unknown');
      throw new Problem(503, 'Hub unavailable');
    }
  }
  async function drive(client, flow) {
    let step = flow.next();
    while (!step.done) step = flow.next(await execute(client, step.value));
    return step.value;
  }
  const hub = operations((method, args) =>
    scoped(args[0].tenant, method === 'state' || method === 'metrics', (client, now) =>
      drive(client, transactions(now)[method](...args)),
    ),
  );
  const { ingest, stop } = submissions(scoped, drive);
  function compact(policy) {
    const { tenant, apply, limit } = retentionPlan(policy);
    return scoped(tenant, !apply, async (client, now) => {
      const cutoff = new Date(now - policy.keepDays * 86400000).toISOString();
      const { rows } = await client.query(
        `
        SELECT e.id,e.attempt,e.data FROM events e JOIN latest l ON l.tenant=e.tenant AND l.id=e.id
        WHERE e.tenant=$1 AND e.occurredAt<$2 AND l.status='delivered' AND l.errorCode=''
        AND NOT EXISTS (SELECT 1 FROM events n WHERE n.tenant=e.tenant AND n.id=e.id AND n.occurredAt>=$2)
        AND NOT EXISTS (SELECT 1 FROM actions a WHERE a.tenant=e.tenant AND a.resourceId=e.id
            AND a.type='retry' AND a.status IN ('requested','approved','running'))
        ORDER BY e.occurredAt,e.id,e.attempt LIMIT $3`,
        [tenant, cutoff, limit],
      );
      const summary = { tenant, cutoff, apply, attempts: rows.length, runId: null };
      if (!apply || !rows.length) return summary;
      const ids = rows.map((r) => r.id),
        attempts = rows.map((r) => r.attempt);
      await client.query(
        'INSERT INTO event_fingerprints SELECT $1,* FROM unnest($2::text[], $3::int[], $4::text[])',
        [tenant, ids, attempts, rows.map((r) => fingerprint(r.data))],
      );
      const removed = await client.query(
        'DELETE FROM events e USING unnest($2::text[],$3::int[]) AS x(id,attempt) WHERE e.tenant=$1 AND e.id=x.id AND e.attempt=x.attempt',
        [tenant, ids, attempts],
      );
      if (removed.rowCount !== rows.length) throw Error('Unexpected retention count');
      await client.query(
        'DELETE FROM latest l WHERE tenant=$1 AND id=ANY($2::text[]) AND NOT EXISTS (SELECT 1 FROM events WHERE tenant=l.tenant AND id=l.id)',
        [tenant, ids],
      );
      summary.runId = randomUUID();
      await client.query('INSERT INTO retention_runs VALUES($1,$2,$3,$4,$5)', [
        tenant,
        summary.runId,
        new Date(now).toISOString(),
        cutoff,
        rows.length,
      ]);
      return summary;
    });
  }
  return {
    ...hub,
    ingest,
    ready,
    compact,
    close: async () => {
      await stop();
      await close();
    },
  };
}
