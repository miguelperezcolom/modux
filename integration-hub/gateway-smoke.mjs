// Run from the repository root. No live endpoints or pre-existing credentials are used.
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { once } from 'node:events';
import { openHub } from './hub.mjs';
import { identities, server } from './server.mjs';

const credentials = {
  HUB_TOKEN_AGENT: randomBytes(32).toString('hex'),
  HUB_TOKEN_VIEWER: randomBytes(32).toString('hex'),
};
const integrationId = 'orders.shipping';
const tenant = {
  id: 'sample',
  integrations: [{ id: integrationId, source: 'Sales', target: 'Shipping', owner: 'Ops', version: '1', sloMs: 250 }],
  principals: [
    { actor: 'sender', role: 'agent', integrationId, tokenEnv: 'HUB_TOKEN_AGENT' },
    { actor: 'reader', role: 'viewer', tokenEnv: 'HUB_TOKEN_VIEWER' },
  ],
};
const hub = openHub(':memory:');
const api = server(hub, identities([tenant], credentials, (input) => input));
try {
  api.listen(0, '127.0.0.1');
  await once(api, 'listening');
  const port = api.address().port;
  const test = spawn(
    'mvn',
    ['-B', '-ntp', '-f', 'model-driven-generator/pom.xml', 'test', '-Dtest=GatewayHubTelemetryTest', '-Dmodux.gatewaySmoke=true'],
    {
      stdio: 'inherit',
      env: {
        ...process.env,
        MODUX_GATEWAY_SMOKE_PORT: String(port),
        MODUX_GATEWAY_SMOKE_AGENT: credentials.HUB_TOKEN_AGENT,
      },
    },
  );
  const [code] = await once(test, 'close');
  assert.equal(code, 0, 'The generated gateway must complete its HTTP calls');
  const response = await fetch(`http://127.0.0.1:${port}/api/state`, {
    headers: { Authorization: 'Bearer ' + credentials.HUB_TOKEN_VIEWER },
  });
  assert.equal(response.status, 200);
  const state = await response.json();
  assert.ok(!JSON.stringify(state).includes('private'));
  assert.ok(!JSON.stringify(state).includes(credentials.HUB_TOKEN_AGENT));
  const { messages, integrations, incidents } = state;
  assert.equal(messages.length, 2);
  assert.ok(messages.every((event) => event.operation === 'submitOrder' && event.attempt === 1));
  assert.notEqual(messages[0].id, messages[1].id);
  assert.deepEqual(messages.map((event) => event.status), ['delivered', 'failed']);
  assert.equal(incidents.length, 1);
  assert.equal(incidents[0].errorCode, 'UPSTREAM_5XX');
  assert.equal(incidents[0].status, 'resolved');
  assert.equal(integrations[0].pending, 0);
  assert.equal(integrations[0].errorRate, 0.5);
  console.log('Gateway smoke passed. Two exchanges, distinct IDs, resolved incident, zero pending deliveries.');
} finally {
  api.close();
  hub.close();
}
