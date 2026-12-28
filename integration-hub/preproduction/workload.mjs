import { measuredSender, mixSeconds, sustained } from './sustained.mjs';
import { randomUUID } from 'node:crypto';
import assert from 'node:assert/strict';
import { setTimeout as wait } from 'node:timers/promises';
const seconds = mixSeconds(process.env.HUB_LAB_MIX_SECONDS);

export async function exercise({ operator, approver, machine, replace, promote, verify }) {
  const events = new Map();
  async function human(page, path, body, status = 200, key = randomUUID()) {
    const response = await page.evaluate(
      async ({ path, body, key }) => {
        const { binding } = await (await fetch('/api/session')).json();
        const r = await fetch('/api/' + path, {
          method: body ? 'POST' : 'GET',
          headers: { 'X-Hub-Session': binding, 'Content-Type': 'application/json', 'Idempotency-Key': key },
          body: JSON.stringify(body),
        });
        return { status: r.status, data: await r.json() };
      },
      { path, body, key },
    );
    assert.equal(response.status, status);
    return response.data;
  }
  function event() {
    return {
      id: randomUUID(),
      attempt: 1,
      status: 'delivered',
      integrationId: 'erp',
      operation: 'confirm',
      durationMs: 42,
      errorCode: '',
      occurredAt: new Date().toISOString(),
      traceId: randomUUID(),
      correlationId: randomUUID(),
    };
  }
  async function post(i, e) {
    const r = await machine('agent', i, 'events', e);
    events.set(e.id, 'lab' + i);
    return r;
  }
  const scale = process.env.HUB_LAB_EXTENDED === '1' ? 5 : 1;
  for (const [tenants, concurrency, count] of [
    [1, 1, 100],
    [1, 12, 600 * scale],
    [4, 12, 600 * scale],
    [4, 24, 1600 * scale],
  ]) {
    const { submit, stats, check } = measuredSender(machine);
    const samples = [];
    let next = 0;
    const start = performance.now();
    await Promise.all(
      Array.from({ length: concurrency }, async () => {
        while (next < count) {
          const i = next++ % tenants,
            e = event(),
            sent = performance.now();
          await submit(i, e);
          events.set(e.id, 'lab' + i);
          samples.push(performance.now() - sent);
        }
      }),
    );
    const perSecond = Math.round((count * 1000) / (performance.now() - start));
    samples.sort((a, b) => a - b);
    const pct = (p) => Math.ceil(samples[Math.ceil(count * p) - 1]);
    console.log(
      JSON.stringify({
        tenants,
        concurrency,
        count,
        perSecond,
        ...stats,
        p50: pct(0.5),
        p95: pct(0.95),
        p99: pct(0.99),
      }),
    );
    assert.equal(samples.length, count);
    check(count);
    const view = await human(operator, 'state');
    assert.ok(view.messages.length > 0);
    assert.ok(view.messages.every((m) => events.get(m.id) === 'lab0'));
    assert.equal(view.integrations[0].volume, [...events.values()].filter((t) => t === 'lab0').length);
  }
  const expected = await sustained({
    machine,
    event,
    events,
    seconds,
  });
  const input = { type: 'pause', resourceId: 'erp' },
    key = randomUUID();
  const proposal = await human(operator, 'actions', input, 202, key);
  const decision = 'actions/' + proposal.id + '/approve';
  await human(operator, decision, {}, 403);
  await human(approver, decision, {});
  const claim = await machine('worker', 0, 'claim', {});
  assert.equal(claim.id, proposal.id);
  const receipt = { lease: claim.lease, ok: true, durationMs: 20, errorCode: '' };
  const finish = 'actions/' + claim.id + '/finish';
  assert.equal((await machine('worker', 0, finish, receipt)).status, 'completed');
  await replace();
  assert.equal((await human(operator, 'actions', input, 202, key)).id, proposal.id);
  const last = event();
  // Drop the reply at the reverse proxy only after Hub has committed the event.
  await assert.rejects(machine('agent', 1, 'events', last, true), { message: 'unavailable' });
  let interrupted = 0,
    done = false;
  async function stream() {
    while (!done) {
      const e = event(),
        end = Date.now() + 30000;
      for (;;) {
        try {
          await post(2, e);
          break;
        } catch (error) {
          const transient =
            error.message === 'unavailable' ||
            error.name === 'TimeoutError' ||
            ['ECONNRESET', 'UND_ERR_SOCKET'].includes(error.cause?.code);
          if (!transient || Date.now() > end) throw error;
          interrupted++;
          await wait(100);
        }
      }
      await wait(25);
    }
  }
  let failure;
  const active = stream().catch((error) => {
    failure = error;
  });
  try {
    await wait(250);
    const start = performance.now();
    await promote(() => {
      if (failure) throw failure;
      return interrupted > 0;
    });
    await activeRecovery();
    assert.ok(performance.now() - start < 30000, 'Local recovery exceeded 30 seconds');
    console.log(
      JSON.stringify({ promotionToVerifiedReplayMs: Math.round(performance.now() - start), interrupted }),
    );
  } finally {
    done = true;
    await active;
  }
  async function activeRecovery() {
    assert.equal((await post(1, last)).duplicate, true);
    assert.equal((await machine('worker', 0, finish, receipt)).status, 'completed');
    assert.equal((await human(approver, 'state')).integrations[0].paused, true);
  }
  if (failure) throw failure;
  await verify(events, expected);
  console.log(JSON.stringify({ verifiedMessages: events.size, missing: 0, duplicates: 0, actions: 1 }));
}
