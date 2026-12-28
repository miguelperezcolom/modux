import { createServer } from 'node:http';
import { readFileSync, existsSync, realpathSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import { createHash, randomBytes, randomUUID } from 'node:crypto';
import { openHub, Problem, check, identifier, fields } from './hub.mjs';

export function identities(tenants, env, normalize, issuer) {
  const users = new Map(),
    seen = new Set();
  if (issuer) users.subjects = new Map();
  for (const { id: tenant, integrations: input, principals } of tenants) {
    check(identifier(tenant) && !seen.has(tenant));
    seen.add(tenant);
    const integrations = input.map(normalize);
    const ids = new Set(integrations.map((i) => i.id));
    check(ids.size === integrations.length && ids.size > 0);
    const managed = principals.filter((p) => p.role === 'worker').map((p) => p.integrationId);
    for (const principal of principals) {
      const { actor, role, integrationId, tokenEnv, subject } = principal;
      if (issuer && ['viewer', 'operator', 'approver'].includes(role)) {
        fields(principal, ['subject', 'role']);
        check(typeof subject === 'string' && /^[!-~]{1,255}$/.test(subject) && !users.subjects.has(subject));
        // A role change or a new display name must not let a requester approve their own proposal.
        const actor = 'oidc.' + createHash('sha256').update(JSON.stringify([issuer, subject])).digest('hex');
        users.subjects.set(subject, { tenant, actor, role, integrations, managed });
        continue;
      }
      check(subject === undefined && !(issuer && String(actor).startsWith('oidc.')));
      check(identifier(actor) && ['viewer', 'operator', 'approver', 'agent', 'worker', 'metrics'].includes(role));
      if (role === 'metrics') fields(principal, ['actor', 'role', 'tokenEnv']);
      if (['agent', 'worker'].includes(role)) check(ids.has(integrationId));
      check(typeof tokenEnv === 'string' && /^HUB_TOKEN_[A-Z0-9_]+$/.test(tokenEnv));
      const token = env[tokenEnv];
      check(
        typeof token === 'string' && /^[A-Za-z0-9_-]{32,256}$/.test(token) && !users.has(token),
        400,
        'Missing, malformed or duplicate Hub credential',
      );
      users.set(token, { tenant, actor, role, integrationId, integrations, managed });
    }
  }
  check(issuer ? users.subjects.size : users.size);
  return users;
}
async function body(req) {
  check(req.headers['content-type']?.split(';')[0] === 'application/json', 415, 'Expected application/json');
  let data = '',
    size = 0;
  req.setEncoding('utf8');
  for await (const part of req.iterator({ destroyOnReturn: false })) {
    size += Buffer.byteLength(part);
    check(size <= 8192, 413, 'Message too large');
    data += part;
  }
  try {
    return JSON.parse(data);
  } catch {
    throw new Problem(400, 'Invalid JSON');
  }
}
export function server(hub, users) {
  return createServer({ requestTimeout: 15000 }, async (req, res) => {
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('Referrer-Policy', 'no-referrer');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader(
      'Content-Security-Policy',
      "default-src 'self'; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'; object-src 'none'; form-action 'none'",
    );
    const send = (value, status = 200) => {
      res.writeHead(status, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify(value));
    };
    if (req.method === 'GET' && req.url === '/livez') return send({ ok: true });
    if (req.method === 'GET' && req.url === '/readyz') {
      try {
        await hub.ready();
        return send({ ok: true });
      } catch {
        return send({ ok: false }, 503);
      }
    }
    try {
      const path = req.url;
      if (req.method === 'GET' && path === '/api/session')
        return send(users.oidc ? await users.oidc.session(req) : { sso: false });
      if (users.oidc && path.startsWith('/auth/')) return await users.oidc.handle(req, res);
      if (req.method === 'GET' && !path.startsWith('/api/')) {
        const name = path === '/' ? 'index.html' : path.slice(1);
        check(/^(index\.html|[a-zA-Z0-9_-]+\.(js|css|svg))$/.test(name), 404, 'Not found');
        const file = new URL('./public/' + name, import.meta.url);
        check(existsSync(file), 404, 'Console not installed');
        const content = readFileSync(file);
        res.writeHead(200, {
          'Content-Type': {
            html: 'text/html; charset=utf-8',
            js: 'text/javascript',
            css: 'text/css',
            svg: 'image/svg+xml',
          }[name.split('.')[1]],
        });
        return res.end(content);
      }
      const p = users.oidc && req.headers.authorization === undefined
        ? await users.oidc.authenticate(req)
        : users.get(/^Bearer ([A-Za-z0-9_-]+)$/.exec(req.headers.authorization)?.[1]);
      check(p, 401, 'Missing or invalid credential');
      if (req.method === 'GET' && path === '/api/metrics') {
        const metrics = await hub.metrics(p);
        res.writeHead(200, { 'Content-Type': 'text/plain; version=0.0.4; charset=utf-8' });
        return res.end(metrics);
      }
      if (req.method === 'GET' && path === '/api/state') return send(await hub.state(p));
      check(req.method === 'POST', 404, 'Not found');
      const data = await body(req);
      if (path === '/api/events') return send(await hub.ingest(p, data));
      if (path === '/api/actions')
        return send(await hub.request(p, data, req.headers['idempotency-key']), 202);
      if (path === '/api/claim') {
        fields(data, []);
        return send(await hub.claim(p));
      }
      const match = /^\/api\/actions\/([a-f0-9-]+)\/(approve|reject|finish)$/.exec(path);
      check(match, 404, 'Not found');
      if (match[2] === 'finish') return send(await hub.finish(p, match[1], data));
      fields(data, []);
      return send(await hub.decide(p, match[1], match[2] === 'approve'));
    } catch (e) {
      if (e instanceof Problem && e.status === 413) {
        req.resume();
        res.setHeader('Connection', 'close');
      }
      if (e instanceof Problem) return send({ error: e.message }, e.status);
      send({ error: 'Hub unavailable' }, 500);
    }
  });
}

function demo(hub) {
  const integrations = ['booking-pms', 'crm', 'erp'].map((id, i) => ({
    id,
    source: i === 1 ? 'PMS' : 'CRS',
    target: ['PMS', 'CRM', 'ERP'][i],
    version: '1.2.' + i,
    sloMs: 250,
    owner: 'Connectivity',
    runbook: 'OPS/' + id,
  }));
  const users = new Map();
  const managed = ['booking-pms', 'crm'];
  const identity = (role, integrationId) => ({
    role,
    tenant: 'sandbox',
    actor: 'demo-' + role,
    integrations,
    managed,
    integrationId,
  });
  for (const role of ['viewer', 'operator', 'approver']) {
    const token = randomBytes(32).toString('hex');
    users.set(token, identity(role));
    console.log('Temporary demo ' + role + ' token: ' + token);
  }
  for (let i = 0; i < 60; i++) {
    const integrationId = integrations[i % 3].id;
    const bad = i % 9 === 0;
    hub.ingest(identity('agent', integrationId), {
      id: randomUUID(),
      integrationId,
      operation: ['sendBooking', 'updateProfile', 'postInvoice'][i % 3],
      correlationId: randomUUID(),
      traceId: randomUUID(),
      attempt: 1,
      status: bad ? 'dead' : 'delivered',
      errorCode: bad ? 'TIMEOUT' : '',
      durationMs: bad ? 5000 : 55 + ((i * 7) % 165),
      occurredAt: new Date(Date.now() - i * 50000).toISOString(),
    });
  }
  // This adapter only exists in the ephemeral sandbox. It has no network or production access.
  setInterval(() => {
    for (const g of managed) {
      const worker = identity('worker', g),
        a = hub.claim(worker);
      if (a) hub.finish(worker, a.id, { lease: a.lease, ok: true, durationMs: 90, errorCode: '' });
    }
  }, 1000).unref();
  return users;
}
if (
  import.meta.main ??
  (process.argv[1] &&
    existsSync(process.argv[1]) &&
    import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href)
) {
  process.umask(0o077);
  const sandbox = process.argv.includes('--demo');
  const port = Number(process.env.HUB_PORT || 8193);
  const driver = process.env.HUB_STORE ?? 'sqlite';
  check(['sqlite', 'postgres'].includes(driver));
  const hub =
    sandbox || driver === 'sqlite'
      ? openHub(sandbox ? ':memory:' : process.env.HUB_DB || 'hub.sqlite')
      : await (await import('./postgres/store.mjs')).openPostgres();
  let users;
  if (sandbox) users = demo(hub);
  else {
    const config = JSON.parse(readFileSync(process.env.HUB_CONFIG, 'utf8'));
    // Policies can be exported from the editor, or supplied directly as deployment metadata.
    const policy = new URL('./policy.mjs', import.meta.url);
    const normalize = existsSync(policy) ? (await import(policy)).validatePolicy : manual;
    if (Object.hasOwn(config, 'oidc')) {
      const { createIdentity } = await import('./identity/oidc.mjs');
      users = identities(config.tenants, process.env, normalize, config.oidc?.issuer);
      users.oidc = createIdentity(config.oidc, process.env, users.subjects);
    } else users = identities(config.tenants, process.env, normalize);
  }
  const app = server(hub, users);
  app.listen(port, '127.0.0.1', () =>
    console.log('Modux Integration Hub http://127.0.0.1:' + app.address().port),
  );
  const stop = () => {
    const timer = setTimeout(() => app.closeAllConnections(), 15000);
    timer.unref();
    app.close(async () => {
      clearTimeout(timer);
      await hub.close();
    });
  };
  process.once('SIGTERM', stop);
  process.once('SIGINT', stop);
}

function manual(input) {
  const { id, source, target, version, sloMs, owner, runbook = '' } = input;
  check(identifier(id) && Number.isInteger(sloMs) && sloMs > 0 && sloMs <= 86400000);
  for (const label of [source, target, version, owner])
    check(typeof label === 'string' && /^[\p{L}\p{N}][\p{L}\p{N} ._()+-]{0,119}$/u.test(label));
  check(typeof runbook === 'string' && /^[\p{L}\p{N} ._()/-]{0,160}$/u.test(runbook));
  return { id, source, target, version, sloMs, owner, runbook };
}
