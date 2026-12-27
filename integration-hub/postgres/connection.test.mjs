import { test } from 'node:test';
import assert from 'node:assert/strict';
import { Client } from 'pg';
import { randomUUID } from 'node:crypto';
import { createServer, connect } from 'node:net';
import { once } from 'node:events';
import { setTimeout as wait } from 'node:timers/promises';
import { openPostgres } from './store.mjs';

const actor = () => ({
  tenant: 'test' + randomUUID(),
  actor: 'operator',
  role: 'operator',
  managed: ['erp'],
  integrations: [{ id: 'erp' }],
});
const request = (hub, p, key) => hub.request(p, { type: 'pause', resourceId: 'erp' }, key);

test(
  'lost connection during a tenant transaction returns 503 and releases the pool slot',
  { timeout: 15000 },
  async (t) => {
    const hub = await openPostgres({ migrate: true, max: 1 });
    t.after(() => hub.close());
    const db = new Client();
    await db.connect();
    t.after(() => db.end());
    const p = actor(),
      key = randomUUID();
    await db.query('SELECT pg_advisory_lock(1836020857, hashtext($1))', [p.tenant]);
    const check = assert.rejects(request(hub, p, key), { status: 503 });
    let killed = false;
    for (let i = 0; i < 60 && !killed; i++) {
      const { rows } = await db.query(
        `SELECT pg_terminate_backend(pid) AS killed FROM pg_locks
      WHERE locktype='advisory' AND NOT granted AND classid=1836020857 AND objid=hashtext($1)::oid
      AND pg_backend_pid()=ANY(pg_blocking_pids(pid))`,
        [p.tenant],
      );
      killed = rows[0]?.killed;
      if (!killed) await wait(30);
    }
    assert.ok(killed);
    await check;
    await db.query('SELECT pg_advisory_unlock_all()');
    assert.equal((await request(hub, p, key)).status, 'requested');
  },
);

test(
  'silent database link has bounded probes and writes and recovers on a fresh socket',
  { timeout: 15000 },
  async (t) => {
    let forward = true;
    const sockets = new Set();
    const proxy = createServer((local) => {
      const remote = connect(Number(process.env.PGPORT || 5432), process.env.PGHOST || '127.0.0.1');
      for (const [a, b] of [
        [local, remote],
        [remote, local],
      ]) {
        sockets.add(a);
        a.on('data', (bytes) => {
          if (forward) b.write(bytes);
        });
        a.on('error', () => b.destroy());
        a.on('close', () => {
          sockets.delete(a);
          b.destroy();
        });
      }
    });
    proxy.listen(0, '127.0.0.1');
    await once(proxy, 'listening');
    t.after(() => {
      for (const socket of sockets) socket.destroy();
      proxy.close();
    });
    const hub = await openPostgres({ migrate: true, max: 1, port: proxy.address().port, queryTimeout: 1000 });
    t.after(() => hub.close());
    const p = actor(),
      key = randomUUID();
    await hub.state(p);
    forward = false;
    await Promise.all([assert.rejects(hub.ready()), assert.rejects(request(hub, p, key), { status: 503 })]);
    forward = true;
    await hub.ready();
    assert.equal((await request(hub, p, key)).status, 'requested');
  },
);
