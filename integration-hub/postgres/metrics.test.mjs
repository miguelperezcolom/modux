import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { openPostgres } from './store.mjs';

test('metrics read a tenant snapshot on PostgreSQL', async (t) => {
  const hub = await openPostgres({ migrate: true });
  t.after(() => hub.close());
  const p = {
    tenant: 't' + randomUUID(),
    role: 'metrics',
    integrations: [{ id: 'erp', sloMs: 350 }],
    managed: [],
  };
  const result = await hub.metrics(p);
  assert.match(result, /modux_hub_objective_seconds\{integration="erp"\} 0.35/);
  await assert.rejects(hub.state(p), { status: 403 });
  await assert.rejects(hub.metrics({ ...p, role: 'viewer' }), { status: 403 });
});
