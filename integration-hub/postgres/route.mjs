// Used only by failover.sh with a disposable primary and a real read-only standby.
import { createServer, connect } from 'node:net';
import { once } from 'node:events';
import { setTimeout as wait } from 'node:timers/promises';
import assert from 'node:assert/strict';
import { openPostgres } from './store.mjs';
let target = Number(process.env.PGPORT);
const live = new Set();
const proxy = createServer((local) => {
  const remote = connect(target, '127.0.0.1');
  for (const [a, b] of [
    [local, remote],
    [remote, local],
  ]) {
    live.add(a);
    a.on('error', () => b.destroy());
    a.on('close', () => {
      live.delete(a);
      b.destroy();
    });
    a.pipe(b);
  }
});
proxy.listen(0, '127.0.0.1');
await once(proxy, 'listening');
const hub = await openPostgres({ port: proxy.address().port });
try {
  target = Number(process.env.STANDBY_PORT);
  for (const socket of live) socket.destroy();
  await wait(100);
  await assert.rejects(hub.ready(), /Writer required/);
  const viewer = { role: 'viewer', tenant: 'drill', managed: [], integrations: [] };
  await assert.rejects(hub.state(viewer), { status: 503 });
  // Do not close standby connections. The Hub must discard them itself.
  target = Number(process.env.PGPORT);
  await hub.ready();
  assert.equal((await hub.state(viewer)).tenant, 'drill');
  console.log('Readiness and state recovered when writer routing was restored.');
} finally {
  await hub.close();
  proxy.close();
  for (const socket of live) socket.destroy();
}
