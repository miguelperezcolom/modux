import { randomUUID, createHash } from 'node:crypto';
import { backup, DatabaseSync } from 'node:sqlite';
import {
  createReadStream,
  existsSync,
  lstatSync,
  mkdirSync,
  readFileSync,
  realpathSync,
  writeFileSync,
} from 'node:fs';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { parseArgs } from 'node:util';
import { check, fingerprint, identifier, Problem } from './hub.mjs';

export function retentionPlan(policy) {
  check(policy && typeof policy === 'object' && !Array.isArray(policy));
  check(Object.keys(policy).every((key) => ['tenant', 'keepDays', 'limit', 'apply'].includes(key)));
  const { tenant, keepDays, limit = 500, apply = false } = policy;
  check(identifier(tenant) && typeof apply === 'boolean');
  check(Number.isSafeInteger(limit) && limit >= 1 && limit <= 1000);
  check(Number.isSafeInteger(keepDays) && keepDays >= 1 && keepDays <= 36500);
  const cutoff = new Date(Date.now() - keepDays * 86400000).toISOString();
  return { tenant, cutoff, limit, apply };
}

// Only delivered IDs are terminal. Recovered observations may still receive another attempt.
// Never break a worker's reference even if an agent independently reported delivery.
export function compact(db, policy) {
  const { tenant, cutoff, limit, apply } = retentionPlan(policy);
  db.exec(apply ? 'BEGIN IMMEDIATE' : 'BEGIN');
  try {
    const rows = db
      .prepare(
        `
      SELECT e.id,e.attempt,e.data FROM events e
      JOIN latest l ON l.tenant=e.tenant AND l.id=e.id
      WHERE e.tenant=? AND e.occurredAt<? AND l.status='delivered' AND l.errorCode=''
      AND NOT EXISTS (
        SELECT 1 FROM events n WHERE n.tenant=e.tenant AND n.id=e.id AND n.occurredAt>=?)
      AND NOT EXISTS (
        SELECT 1 FROM actions a WHERE a.tenant=e.tenant AND a.resourceId=e.id
        AND a.type='retry' AND a.status IN ('requested','approved','running'))
      ORDER BY e.occurredAt,e.id,e.attempt LIMIT ?
    `,
      )
      .all(tenant, cutoff, cutoff, limit);
    const result = { tenant, cutoff, apply, attempts: rows.length, runId: null };
    if (apply && rows.length) {
      const remember = db.prepare(`INSERT INTO event_fingerprints(tenant,id,attempt,digest) VALUES(?,?,?,?)
        ON CONFLICT(tenant,id,attempt) DO NOTHING`);
      const saved = db.prepare('SELECT digest FROM event_fingerprints WHERE tenant=? AND id=? AND attempt=?');
      const remove = db.prepare('DELETE FROM events WHERE tenant=? AND id=? AND attempt=?');
      const retire = db.prepare(`DELETE FROM latest WHERE tenant=? AND id=?
        AND NOT EXISTS (SELECT 1 FROM events WHERE tenant=latest.tenant AND id=latest.id)`);
      for (const { id, attempt, data } of rows) {
        const hash = fingerprint(data);
        if (!remember.run(tenant, id, attempt, hash).changes) {
          // A downgraded writer may have accepted an already expired attempt.
          check(saved.get(tenant, id, attempt)?.digest === hash, 409, 'Stored event fingerprint mismatch');
        }
        check(remove.run(tenant, id, attempt).changes === 1);
        retire.run(tenant, id);
      }
      result.runId = randomUUID();
      db.prepare('INSERT INTO retention_runs(tenant,id,at,cutoff,attempts) VALUES(?,?,?,?,?)').run(
        tenant,
        result.runId,
        new Date().toISOString(),
        cutoff,
        rows.length,
      );
    }
    db.exec('COMMIT');
    return result;
  } catch (e) {
    if (db.isTransaction) db.exec('ROLLBACK');
    throw e;
  }
}

function openExisting(path, readOnly) {
  check(lstatSync(path).isFile());
  const db = new DatabaseSync(path, { readOnly });
  try {
    db.exec('PRAGMA trusted_schema=OFF; PRAGMA busy_timeout=3000');
    // Reject unrelated files and old Hub versions before issuing any writes.
    const expected = [
      'events',
      'latest',
      'event_fingerprints',
      'retention_runs',
      'actions',
      'audit',
      'recovery',
      'controls',
      'incidents',
    ];
    const tables = db.prepare("SELECT name FROM sqlite_schema WHERE type='table'").all();
    check(
      expected.every((name) => tables.some((row) => row.name === name)),
      400,
      'Unsupported Hub schema',
    );
    return db;
  } catch (e) {
    db.close();
    throw e;
  }
}

async function digest(file) {
  const hash = createHash('sha256');
  for await (const chunk of createReadStream(file)) hash.update(chunk);
  return hash.digest('hex');
}

export function snapshot(source, directory, progress) {
  return copy('snapshot', source, directory, progress);
}

async function copy(command, source, directory, progress) {
  const restore = command === 'restore';
  const file = restore ? join(source, 'hub.sqlite') : source;
  const target = join(directory, 'hub.sqlite');
  if (restore) {
    const manifest = join(source, 'sha256');
    check(lstatSync(file).isFile() && lstatSync(manifest).isFile());
    const expected = readFileSync(manifest, 'utf8').trim();
    check((await digest(file)) === expected, 400, 'Snapshot checksum mismatch');
    // A snapshot must be immutable and self-contained, including at the point of restore.
    for (const suffix of ['-wal', '-shm', '-journal']) {
      check(!lstatSync(file + suffix, { throwIfNoEntry: false }), 400, 'Unexpected snapshot sidecar');
    }
  }
  const db = openExisting(file, true);
  try {
    // Refuse to overwrite any existing directory, including a running Hub or a previous backup.
    mkdirSync(directory, { mode: 0o700 });
    // Pin one WAL read view across all backup steps. Without an explicit read
    // transaction, a concurrent commit can restart the copy between every step.
    db.exec('BEGIN');
    db.prepare('SELECT count(*) FROM sqlite_schema').get();
    await backup(db, target, progress ? { progress } : {});
    db.exec('COMMIT');
  } finally {
    db.close();
  }
  const copy = openExisting(target, false);
  try {
    check(copy.prepare('PRAGMA journal_mode=DELETE').get().journal_mode === 'delete');
    check(
      copy.prepare('PRAGMA integrity_check').get().integrity_check === 'ok',
      400,
      'SQLite integrity check failed',
    );
  } finally {
    copy.close();
  }
  const sha256 = await digest(target);
  if (!restore) writeFileSync(join(directory, 'sha256'), sha256 + '\n', { flag: 'wx', mode: 0o600 });
  return { command, sha256 };
}

function integer(value) {
  check(typeof value === 'string' && /^[1-9][0-9]*$/.test(value));
  return Number(value);
}

async function main([command, source, ...args]) {
  if (command === 'snapshot' || command === 'restore') {
    check(args.length === 1);
    return copy(command, source, args[0]);
  }
  check(command === 'compact');
  const { values, tokens } = parseArgs({
    args,
    tokens: true,
    options: {
      tenant: { type: 'string' },
      'keep-days': { type: 'string' },
      limit: { type: 'string' },
      apply: { type: 'boolean' },
    },
  });
  check(tokens.length === Object.keys(values).length);
  const policy = {
    tenant: values.tenant,
    keepDays: integer(values['keep-days']),
    limit: values.limit === undefined ? 500 : integer(values.limit),
    apply: values.apply === true,
  };
  const db = openExisting(source, !policy.apply);
  try {
    return compact(db, policy);
  } finally {
    db.close();
  }
}

if (
  import.meta.main ??
  (process.argv[1] &&
    existsSync(process.argv[1]) &&
    import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href)
) {
  process.umask(0o077);
  try {
    console.log(JSON.stringify(await main(process.argv.slice(2))));
  } catch (e) {
    const reason =
      e instanceof Problem ? e.message : e.code === 'EEXIST' ? 'Destination already exists' : e.code;
    console.error('Hub maintenance failed.', reason || 'Check arguments, locks and storage.');
    process.exitCode = 1;
  }
}
