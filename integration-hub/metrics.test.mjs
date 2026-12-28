import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID, randomBytes } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { openHub } from './hub.mjs';
import { identities, server } from './server.mjs';

test('a scrape reads only its tenant gauges, including when human users use OIDC', async (t) => {
  const hub = openHub(':memory:');
  const id = 'erp';
  const env = {
    HUB_TOKEN_METRICS: randomBytes(32).toString('hex'),
    HUB_TOKEN_AGENT: randomBytes(32).toString('hex'),
  };
  const users = identities(
    [
      {
        id: 'north',
        integrations: [{ id, owner: 'private', sloMs: 250 }],
        principals: [
          { role: 'viewer', subject: 'person' },
          { role: 'metrics', actor: 'collector', tokenEnv: 'HUB_TOKEN_METRICS' },
          { role: 'agent', actor: 'publisher', integrationId: id, tokenEnv: 'HUB_TOKEN_AGENT' },
        ],
      },
    ],
    env,
    (x) => x,
    'https://issuer.example',
  );
  const app = server(hub, users);
  await new Promise((resolve) => app.listen(0, '127.0.0.1', resolve));
  t.after(() => {
    app.close();
    hub.close();
  });
  const get = (token, path = 'metrics') =>
    fetch('http://127.0.0.1:' + app.address().port + '/api/' + path, {
      headers: token ? { authorization: 'Bearer ' + token } : {},
    });
  assert.equal((await get()).status, 401);
  assert.equal((await get(env.HUB_TOKEN_AGENT)).status, 403);
  assert.equal((await get(env.HUB_TOKEN_METRICS, 'state')).status, 403);
  const event = {
    id: randomUUID(),
    attempt: 1,
    status: 'failed',
    operation: 'confirm',
    durationMs: 125,
    errorCode: 'TIMEOUT',
    occurredAt: new Date().toISOString(),
    integrationId: id,
    traceId: randomUUID(),
    correlationId: randomUUID(),
  };
  const agent = users.get(env.HUB_TOKEN_AGENT);
  hub.ingest({ ...agent, tenant: 'south' }, event);
  const empty = await (await get(env.HUB_TOKEN_METRICS)).text();
  assert.match(empty, /modux_hub_attempts_1h\{integration="erp"\} 0/);
  assert.doesNotMatch(empty, /^modux_hub_duration/m);
  assert.throws(() => hub.ingest(users.get(env.HUB_TOKEN_METRICS), event), { status: 403 });
  for (const method of ['request', 'decide', 'claim', 'finish']) {
    assert.throws(() => hub[method](users.get(env.HUB_TOKEN_METRICS)), { status: 403 });
  }
  hub.ingest(agent, event);
  const response = await get(env.HUB_TOKEN_METRICS);
  assert.equal(response.status, 200);
  assert.match(response.headers.get('content-type'), /text\/plain; version=0.0.4/);
  const body = await response.text();
  assert.doesNotMatch(body, /private|person|north|south|publisher|TIMEOUT/);
  for (const key of [event.traceId, event.correlationId, event.id]) assert.ok(!body.includes(key));
  for (const [key, value] of Object.entries({
    attempts_1h: 1,
    error_ratio_1h: 1,
    duration_p95_1h_seconds: 0.125,
    objective_seconds: 0.25,
    pending: 0,
    unresolved: 1,
    paused: 0,
  })) {
    assert.ok(body.includes('modux_hub_' + key + '{integration="erp"} ' + value + '\n'));
  }
  const dashboard = JSON.parse(readFileSync(new URL('./observability/dashboard.json', import.meta.url)));
  for (const panel of dashboard.panels)
    for (const { expr } of panel.targets) {
      assert.ok(expr.includes('job='));
      assert.ok(body.includes('# TYPE ' + expr.split('{')[0] + ' gauge'));
    }
});
