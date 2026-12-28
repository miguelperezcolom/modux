import { soak, audit, duration } from './soak.mjs';
import { exercise } from './workload.mjs';
import assert from 'node:assert/strict';
import { spawn, execFileSync } from 'node:child_process';
import { once } from 'node:events';
import { readFileSync, writeFileSync, existsSync, chmodSync } from 'node:fs';
import { createServer } from 'node:https';
import { Agent, request } from 'node:http';
import * as net from 'node:net';
import { setTimeout as wait } from 'node:timers/promises';
import { realm, people, code, config, random } from './realm.mjs';
import { createRequire } from 'node:module';
const seconds = duration(process.env.HUB_LAB_SOAK_SECONDS);
const { Client } = createRequire(new URL('../postgres/store.mjs', import.meta.url))('pg');
const { chromium } = await import('../../editor/node_modules/playwright-core/index.mjs');
const dir = process.env.HUB_LAB_DIR,
  kc = process.env.HUB_LAB_KC,
  sync = process.argv[2];
assert(dir && sync && /^hub-keycloak-[a-f0-9-]+$/.test(kc));
const docker = (...args) =>
  execFileSync('docker', args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }).trim();
const tls = { cert: readFileSync(dir + '/cert.pem'), key: readFileSync(dir + '/key.pem') };
const cleanup = [];
let stopping;
function stop() {
  return (stopping ??= (async () => {
    for (const fn of cleanup.reverse()) {
      try {
        await fn();
      } catch {
        process.exitCode = 1;
      }
    }
  })());
}
for (const signal of ['SIGINT', 'SIGTERM'])
  process.once(signal, async () => {
    await stop();
    process.exit(1);
  });
async function listen(app) {
  app.listen(0, '127.0.0.1');
  await once(app, 'listening');
  cleanup.push(() => {
    app.closeAllConnections?.();
    app.close();
  });
  return app.address().port;
}
async function edge(port) {
  // Bound idle and in-flight upstream sockets to this proxy's lifetime.
  const agent = new Agent({ keepAlive: true, timeout: 15000 });
  cleanup.push(() => agent.destroy());
  return listen(
    createServer(tls, (req, res) => {
      const target = request(
        {
          host: '127.0.0.1',
          agent,
          port: port(),
          method: req.method,
          path: req.url,
          headers: {
            ...req.headers,
            'x-forwarded-proto': 'https',
            'x-forwarded-host': req.headers.host,
            'x-forwarded-port': req.headers.host.split(':')[1],
            connection: 'keep-alive',
          },
        },
        (reply) => {
          if (
            req.headers['x-test-drop'] === 'once' &&
            req.url === '/api/events' &&
            reply.statusCode === 200
          ) {
            reply.resume();
            res.writeHead(503);
            res.end();
            return;
          }
          reply.on('error', () => res.destroy());
          res.writeHead(reply.statusCode, reply.headers);
          reply.pipe(res);
        },
      );
      target.on('error', () => {
        if (res.headersSent) return res.destroy();
        res.writeHead(503, { 'x-lab-proxy-error': '1' });
        res.end();
      });
      req.pipe(target);
    }),
  );
}
async function until(fn, ms = 30000) {
  const end = Date.now() + ms;
  while (Date.now() < end) {
    if (await fn()) return;
    await wait(100);
  }
  throw Error('Readiness deadline exceeded');
}
const fetchLocal = (url, opts = {}) => fetch(url, { signal: AbortSignal.timeout(10000), ...opts });
async function run() {
  let writer = Number(process.env.PGPORT);
  const sockets = new Set();
  const pgPort = await listen(
    net.createServer((local) => {
      const remote = net.connect(writer, '127.0.0.1');
      for (const [a, b] of [
        [local, remote],
        [remote, local],
      ]) {
        sockets.add(a);
        a.on('error', () => b.destroy());
        a.on('close', () => {
          sockets.delete(a);
          b.destroy();
        });
        a.pipe(b);
      }
    }),
  );
  cleanup.push(() => {
    for (const socket of sockets) socket.destroy();
  });
  let kcPort,
    turn = 0;
  const apps = [];
  const origin = 'https://localhost:' + (await edge(() => apps[turn++ % apps.length].port));
  const host = 'https://127.0.0.1:' + (await edge(() => kcPort));
  const issuer = host + '/realms/hub';
  const env = {
    ...process.env,
    HUB_STORE: 'postgres',
    PGPORT: String(pgPort),
    HUB_PORT: '0',
    HUB_CONFIG: dir + '/hub.json',
    HUB_OIDC_CLIENT_SECRET: random(),
    HUB_OIDC_COOKIE_KEY: random(),
  };
  const model = config(origin, issuer);
  for (const tenant of model.tenants)
    for (const { tokenEnv } of tenant.principals) if (tokenEnv) env[tokenEnv] = random();
  writeFileSync(env.HUB_CONFIG, JSON.stringify(model));
  writeFileSync(dir + '/hub-realm.json', JSON.stringify(realm(origin, env.HUB_OIDC_CLIENT_SECRET)), {
    mode: 0o644,
  });
  chmodSync(dir + '/hub-realm.json', 0o644);
  docker(
    'create',
    '--name',
    kc,
    '-v',
    dir + '/hub-realm.json:/opt/keycloak/data/import/hub-realm.json:ro',
    '-p',
    '127.0.0.1::8080',
    'quay.io/keycloak/keycloak:26.4.7',
    'start-dev',
    '--import-realm',
    '--proxy-headers=xforwarded',
    '--hostname=' + host,
  );
  docker('start', kc);
  kcPort = Number(docker('port', kc, '8080/tcp').split(':').at(-1));
  await until(async () => {
    try {
      return (await fetchLocal(issuer + '/.well-known/openid-configuration')).ok;
    } catch {
      return false;
    }
  }, 120000);
  console.log('Keycloak ready');
  async function replica() {
    const child = spawn(process.execPath, ['server.mjs'], {
      cwd: new URL('../', import.meta.url),
      env,
      stdio: ['ignore', 'pipe', 'inherit'],
    });
    const exit = once(child, 'exit');
    cleanup.push(async () => {
      child.kill();
      await exit;
    });
    const [line] = await Promise.race([
      once(child.stdout, 'data'),
      exit.then(() => {
        throw Error('Hub startup failed');
      }),
    ]);
    apps.push({ child, exit, port: Number(new URL(String(line).trim().split(' ').at(-1)).port) });
  }
  await replica();
  await replica();
  const browser = await chromium.launch(
    process.env.CHROME ? { executablePath: process.env.CHROME } : { channel: 'chrome' },
  );
  cleanup.push(() => browser.close());
  async function login(person) {
    const page = await browser.newPage({ ignoreHTTPSErrors: true });
    page.setDefaultTimeout(10000);
    await page.goto(origin);
    await page.locator('#sso').click();
    await page.locator('#username').fill(person.username);
    await page.locator('#password').fill(person.password);
    await page.locator('#kc-login').click();
    await page.locator('#otp').waitFor();
    if (Date.now() % 30000 > 28000) await wait(2100);
    await page.locator('#otp').fill(code(person));
    await page.locator('#kc-login').click();
    if (person.username === 'unassigned') {
      await page.waitForURL(origin + '/#sign-in-failed');
      assert.equal(
        await page.evaluate(async () => (await (await fetch('/api/session')).json()).binding),
        undefined,
      );
    } else {
      await page.locator('.metrics').waitFor();
      assert.equal(await page.locator('#identity small').textContent(), person.username);
    }
    return page;
  }
  const operator = await login(people[0]),
    approver = await login(people[1]);
  await login(people[2]);
  console.log('Keycloak MFA verified for both roles and denied an unassigned account');
  const lab = {
    async verifySoak(workers) {
      const db = new Client({ port: writer });
      await db.connect();
      try {
        await audit(db, workers);
      } finally {
        await db.end();
      }
    },
    operator,
    approver,
    async machine(role, i, path, body, drop = false) {
      const token = env['HUB_TOKEN_' + role.toUpperCase() + i];
      const r = await fetchLocal(origin + '/api/' + path, {
        method: 'POST',
        headers: {
          ...(drop ? { 'x-test-drop': 'once' } : {}),
          authorization: 'Bearer ' + token,
          'content-type': 'application/json',
        },
        body: JSON.stringify(body),
      });
      if (r.status === 503) {
        await r.text();
        throw Object.assign(Error('unavailable'), { proxy: r.headers.has('x-lab-proxy-error') });
      }
      assert.equal(r.status, 200);
      return r.json();
    },
    async replace() {
      const old = apps.shift();
      old.child.kill('SIGKILL');
      await old.exit;
      await operator.reload();
      await operator.locator('.metrics').waitFor();
      await replica();
    },
    async promote(sawInterruption) {
      writeFileSync(sync + '/promote', '');
      await until(() => existsSync(sync + '/ready'));
      // Wait until the stream has observed the outage before switching the route.
      await until(sawInterruption);
      writer = Number(process.env.STANDBY_PORT);
      for (const socket of sockets) socket.destroy();
      await until(async () =>
        (
          await Promise.all(
            apps.map(async (app) => {
              try {
                const response = await fetchLocal('http://127.0.0.1:' + app.port + '/readyz');
                await response.text();
                return response.ok;
              } catch (error) {
                if (
                  error.name === 'TimeoutError' ||
                  ['ECONNRESET', 'UND_ERR_SOCKET'].includes(error.cause?.code)
                )
                  return false;
                throw error;
              }
            }),
          )
        ).every(Boolean),
      );
    },
    async verify(events, expected) {
      const db = new Client({ port: writer });
      await db.connect();
      try {
        const result = await db.query("SELECT id,tenant,attempt,data->>'status' AS status FROM events");
        const seen = new Set(),
          pending = new Map(expected);
        const mixedIds = new Set([...expected.keys()].map((k) => k.split(':')[0]));
        for (const row of result.rows) {
          assert.equal(events.get(row.id), row.tenant);
          seen.add(row.id);
          if (mixedIds.has(row.id)) {
            const key = row.id + ':' + row.attempt;
            assert.equal(row.status, pending.get(key));
            assert.ok(pending.delete(key));
          } else {
            assert.equal(row.attempt, 1);
            assert.equal(row.status, 'delivered');
          }
        }
        assert.equal(pending.size, 0);
        assert.equal(seen.size, events.size);
        assert.equal(result.rowCount, events.size - mixedIds.size + expected.size);
        assert.equal(
          (
            await db.query(
              "SELECT count(*)::int AS n FROM latest WHERE status IS DISTINCT FROM 'delivered' OR errorcode IS DISTINCT FROM ''",
            )
          ).rows[0].n,
          0,
        );
        assert.equal(
          (
            await db.query(
              "SELECT count(*)::int AS n FROM incidents WHERE status IS DISTINCT FROM 'resolved'",
            )
          ).rows[0].n,
          0,
        );
        const resolvedTimeouts = (
          await db.query(
            "SELECT count(*)::int AS n FROM incidents WHERE tenant='lab0' AND integrationid='erp' AND errorcode='TIMEOUT' AND status='resolved'",
          )
        ).rows[0].n;
        assert.ok(resolvedTimeouts > 0);
        console.log(
          JSON.stringify({ verifiedAttempts: result.rowCount, resolvedTimeouts, outstandingFaults: 0 }),
        );
        assert.equal((await db.query('SELECT * FROM actions')).rowCount, 1);
        assert.deepEqual(
          (await db.query('SELECT status FROM audit ORDER BY seq')).rows.map((r) => r.status),
          ['requested', 'approved', 'running', 'completed'],
        );
      } finally {
        await db.end();
      }
    },
  };
  if (seconds) await soak(lab, seconds);
  else await exercise(lab);
}
try {
  await run();
} catch (error) {
  console.error(
    error.name,
    error.code || error.cause?.code || '',
    error.stack
      .split('\n')
      .filter((l) => l.includes('at ') && l.includes('.mjs:'))
      .join('\n'),
  );
  process.exitCode = 1;
} finally {
  await stop();
}
