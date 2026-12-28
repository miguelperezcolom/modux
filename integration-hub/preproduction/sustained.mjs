import { setTimeout as wait } from 'node:timers/promises';
import assert from 'node:assert/strict';

export function measuredSender(machine) {
  const stats = { transportRetries: 0, proxyRetries: 0, hubRetries: 0, recoveredAcknowledgements: 0 };
  async function submit(i, e, duplicate = false) {
    let response,
      retries = 0;
    for (;;) {
      try {
        response = await machine('agent', i, 'events', e);
        break;
      } catch (error) {
        if (error.message !== 'unavailable') throw error;
        if (retries === 3) {
          console.error('HTTP 503 retry limit reached', JSON.stringify(stats));
          throw error;
        }
        stats.transportRetries++;
        if (error.proxy) stats.proxyRetries++;
        else stats.hubRetries++;
        await wait(100 * 2 ** retries++);
      }
    }
    if (!duplicate && retries > 0 && response.duplicate === true) stats.recoveredAcknowledgements++;
    else assert.equal(response.duplicate, duplicate);
    return response;
  }
  function check(count) {
    assert.ok(stats.transportRetries <= count * 0.01, 'HTTP 503 retries exceeded 1% of submissions');
  }
  return { submit, stats, check };
}

export async function sustained({ machine, event, events, seconds }) {
  const expected = new Map();
  let requests = 0;
  const { submit, stats, check } = measuredSender(machine);
  async function send(e, duplicate = false) {
    const start = performance.now();
    await submit(0, e, duplicate);
    const ms = performance.now() - start;
    if (!duplicate) {
      events.set(e.id, 'lab0');
      expected.set(e.id + ':' + e.attempt, e.status);
    }
    requests++;
    return ms;
  }
  function report(phase, start, samples) {
    const elapsed = performance.now() - start;
    samples.sort((a, b) => a - b);
    const pct = (p) => Math.ceil(samples[Math.ceil(samples.length * p) - 1]);
    console.log(
      JSON.stringify({
        phase,
        requests: samples.length,
        ms: Math.round(elapsed),
        requestsPerSecond: Math.round((samples.length * 1000) / elapsed),
        p50: pct(0.5),
        p95: pct(0.95),
        p99: pct(0.99),
      }),
    );
  }
  // The regular rehearsal already exercised the browser, pool and database.
  for (let round = 1; round <= 3; round++) {
    const start = performance.now(),
      samples = [];
    for (let i = 0; i < 200; i++) samples.push(await send(event()));
    report('warm-sequential-' + round, start, samples);
  }
  const start = performance.now(),
    samples = [];
  let cycles = 0;
  await Promise.all(
    Array.from({ length: 12 }, async () => {
      do {
        for (let i = 0; i < 4; i++) samples.push(await send(event()));
        const failed = { ...event(), status: 'failed', errorCode: 'TIMEOUT' };
        samples.push(await send(failed), await send(failed, true));
        const retry = {
          ...failed,
          attempt: 2,
          status: 'delivered',
          errorCode: '',
          occurredAt: new Date().toISOString(),
        };
        samples.push(await send(retry), await send(retry, true));
        cycles++;
      } while (performance.now() - start < seconds * 1000);
    }),
  );
  assert.equal(requests, 600 + 8 * cycles);
  report('mixed', start, samples);
  console.log(
    JSON.stringify({
      cycles,
      ...stats,
      failed: cycles,
      retries: cycles,
      duplicates: cycles * 2,
      uniqueAttempts: expected.size,
    }),
  );
  check(requests);
  return expected;
}

export function mixSeconds(value) {
  const seconds = Number(value ?? 5);
  assert.ok(
    Number.isInteger(seconds) && seconds >= 1 && seconds <= 300,
    'HUB_LAB_MIX_SECONDS must be an integer from 1 to 300',
  );
  return seconds;
}
