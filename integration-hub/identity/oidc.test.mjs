import test from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { identities } from '../server.mjs';
import { createIdentity } from './oidc.mjs';
import { fixture, config, issuer, origin } from './fixture.mjs';

async function setup(t) {
  const { replica, authorize, env } = await fixture(t);
  async function start(role) {
    const app = replica(role);
    await new Promise((resolve) => app.listen(0, '127.0.0.1', resolve));
    t.after(() => app.close());
    return (path, headers = {}, body) =>
      fetch('http://127.0.0.1:' + app.address().port + path, {
        method: body ? 'POST' : 'GET',
        redirect: 'manual',
        headers: { 'Content-Type': 'application/json', 'Idempotency-Key': randomUUID(), ...headers },
        body: body && JSON.stringify(body),
      });
  }
  const a = await start();
  const b = await start();
  const changed = await start('approver');
  async function callback(payload, destination = b) {
    const begin = await a('/auth/start');
    assert.equal(begin.status, 303);
    const url = authorize(begin.headers.get('location'), payload);
    assert.equal(url.origin, origin);
    const result = await destination(url.pathname + url.search, {
      cookie: begin.headers.get('set-cookie').split(';')[0],
    });
    assert.equal(result.status, 303);
    assert.equal(result.headers.get('referrer-policy'), 'no-referrer');
    return result;
  }

  async function login(payload, destination = b) {
    const result = await callback(payload, destination);
    assert.equal(result.headers.get('location'), '/');
    const cookie = result.headers.getSetCookie().find((s) => s.startsWith('__Host-hub-session='));
    assert.match(cookie, /Secure; HttpOnly; SameSite=Lax/);
    const short = cookie.split(';')[0];
    const info = await (await destination('/api/session', { cookie: short })).json();
    assert.ok(info.sso && info.binding && info.expires);
    return { cookie: short, 'x-hub-session': info.binding, origin };
  }
  return { a, b, changed, callback, login, env };
}

test('login and requests cross replicas, two people decide and machine scope remains distinct', async (t) => {
  const { a, b, login, env } = await setup(t);
  const operator = await login({ tenant: 'unused', role: 'viewer' });
  const reader = await login({ sub: 'person-3' });
  const approver = await login({ sub: 'person-2' });
  const info = await (await a('/api/state', operator)).json();
  assert.equal(info.role, 'operator');
  assert.equal(info.tenant, 'north');
  assert.match(info.actor, /^oidc\.[0-9a-f]{64}$/);
  const pause = { type: 'pause', resourceId: 'erp' };
  assert.equal((await a('/api/actions', reader, pause)).status, 403);
  const request = await b('/api/actions', operator, pause);
  assert.equal(request.status, 202);
  const action = await request.json();
  const approved = await a('/api/actions/' + action.id + '/approve', approver, {});
  assert.equal(approved.status, 200);
  assert.equal((await b('/api/claim', operator, {})).status, 403);
  const work = await b('/api/claim', { authorization: 'Bearer ' + env.HUB_TOKEN_WORKER }, {});
  assert.equal((await work.json()).id, action.id);
  const result = await b('/auth/logout', operator, {});
  assert.equal(result.status, 204);
  assert.match(result.headers.get('set-cookie'), /__Host-hub-session=; Path=\/; Max-Age=0/);
});

test('session binding, explicit origin and current assignment are required', async (t) => {
  const { a, changed, login } = await setup(t);
  const operator = await login();
  assert.equal((await a('/api/state', { cookie: operator.cookie })).status, 401);
  assert.equal((await a('/api/actions', { ...operator, origin: 'https://other.example' }, {})).status, 403);
  assert.equal((await changed('/api/state', operator)).status, 401);
  const result = await a('/api/actions', operator, { type: 'pause', resourceId: 'erp' });
  const request = await result.json();
  const switched = await login({}, changed);
  const state = await (await changed('/api/state', switched)).json();
  assert.equal(state.actor, request.actor);
  assert.equal((await changed('/api/actions/' + request.id + '/approve', switched, {})).status, 403);
});

test('unassigned subjects and invalid identity claims fail closed without reflecting details', async (t) => {
  const { callback } = await setup(t);
  for (const claims of [
    { sub: 'unassigned' },
    { aud: 'other' },
    { iss: 'https://other.example' },
    { exp: 1 },
    { nonce: 'invalid' },
    { azp: 'other' },
    { iat: 1 },
  ]) {
    const res = await callback(claims);
    assert.equal(res.headers.get('location'), '/#sign-in-failed');
    assert.equal(res.headers.getSetCookie().length, 1);
    assert.match(res.headers.get('set-cookie'), /^__Host-hub-login=;/);
  }
});

test('fail startup for mixed operator modes, duplicate identities or insecure metadata', () => {
  const principals = [{ role: 'operator', subject: 'person' }];
  const users = () =>
    identities([{ id: 'north', integrations: [{ id: 'one' }], principals }], {}, (x) => x, issuer);
  const subjects = users().subjects;
  principals.push({ role: 'approver', subject: 'person' });
  assert.throws(users);
  principals.pop();
  principals[0].tokenEnv = 'HUB_TOKEN_OPERATOR';
  assert.throws(users);
  const env = {
    HUB_OIDC_CLIENT_SECRET: randomUUID(),
    HUB_OIDC_COOKIE_KEY: Buffer.alloc(32).toString('base64url'),
  };
  assert.throws(() => createIdentity({ ...config, origin: 'http://hub.example' }, env, subjects));
  assert.throws(() =>
    createIdentity({ ...config, token_endpoint: 'http://issuer.example/token' }, env, subjects),
  );
  assert.throws(() => createIdentity(config, {}, subjects));
});
