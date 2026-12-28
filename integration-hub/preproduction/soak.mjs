import assert from 'node:assert/strict';
import { setTimeout as wait } from 'node:timers/promises';
import { randomUUID } from 'node:crypto';

export function duration(value) {
  if (value === undefined) return 0;
  assert.ok(
    /^\d+$/.test(value) && Number(value) >= 10 && Number(value) <= 14400,
    'HUB_LAB_SOAK_SECONDS must be an integer from 10 to 14400',
  );
  return Number(value);
}

function metrics() {
  const ms = new Map();
  let requests = 0,
    retries = 0,
    recovered = 0,
    max = 0;
  return {
    record(start, count, replay) {
      const elapsed = Math.ceil(performance.now() - start);
      ms.set(elapsed, (ms.get(elapsed) ?? 0) + 1);
      requests++;
      retries += count;
      if (replay) recovered++;
      max = Math.max(max, elapsed);
    },
    summary() {
      const sorted = [...ms.keys()].sort((a, b) => a - b);
      function percentile(p) {
        let n = Math.ceil(p * requests);
        for (const k of sorted) if ((n -= ms.get(k)) <= 0) return k;
        return null;
      }
      return {
        requests,
        retries,
        recovered,
        p50: percentile(0.5),
        p95: percentile(0.95),
        p99: percentile(0.99),
        max,
      };
    },
  };
}

export async function audit(db, workers) {
  // Primary keys guarantee uniqueness. Validate membership in the exact expected
  // range per producer, then check cardinality. Never materialize the full run in JS.
  const ranges = workers.map((w) => ({ prefix: w.prefix, owner: 'lab' + w.tenant, n: w.messages }));
  const attempts = ranges.reduce((sum, w) => sum + w.n + Math.floor(w.n / 5), 0);
  const messages = ranges.reduce((sum, w) => sum + w.n, 0);
  for (const table of ['events', 'latest']) {
    const history = table === 'events';
    const query = `WITH ranges AS (
        SELECT * FROM jsonb_to_recordset($1::jsonb) AS x(prefix text,owner text,n int)
      ), entries AS (
        SELECT tenant,id, right(id,12)::bigint AS seq, ${history ? 'attempt' : "(data->>'attempt')::int"} AS a,
          data->>'status' AS state, data->>'errorCode' AS fault,
          ${history ? 'true' : "status='delivered' AND errorCode=''"} AS healthy
        FROM ${table}
      )
      SELECT count(*)::int AS total, count(*) FILTER (WHERE (
        r.owner=e.tenant AND length(id)=16 AND seq BETWEEN 1 AND n AND
        id=r.prefix||lpad(seq::text,12,'0') AND healthy AND
        ((a=1 AND seq%5<>0 AND state='delivered' AND fault='') OR
         (a=2 AND seq%5=0 AND state='delivered' AND fault='')
         ${history ? "OR (a=1 AND seq%5=0 AND state='failed' AND fault='TIMEOUT')" : ''})
      ) IS NOT TRUE)::int AS invalid
      FROM entries e LEFT JOIN ranges r ON left(id,4)=r.prefix`;
    const {
      rows: [row],
    } = await db.query(query, [JSON.stringify(ranges)]);
    assert.deepEqual(row, { total: history ? attempts : messages, invalid: 0 });
  }
  const {
    rows: [{ resolved, open }],
  } = await db.query(
    "SELECT count(*) FILTER (WHERE status='resolved')::int AS resolved,count(*) FILTER (WHERE status IS DISTINCT FROM 'resolved')::int AS open FROM incidents",
  );
  assert.ok(resolved > 0 && open === 0);
  console.log(JSON.stringify({ verifiedMessages: messages, verifiedAttempts: attempts, resolved, open }));
}

export async function soak({ machine, promote, verifySoak }, seconds) {
  const workers = [];
  const log = (data) => console.log(JSON.stringify(data));
  const now = () => performance.now();
  let phase,
    meters,
    started,
    interrupt = 0,
    promoted = false,
    cut,
    ready,
    stop = false;
  const first = Array(4).fill(null);
  function stage(name) {
    if (meters) {
      const tenants = meters.map((m) => m.summary());
      log({ phase, ms: Math.round(now() - started), tenants });
      tenants.forEach((m, i) => {
        const expected = workers
          .filter((w) => w.tenant === i && w.phase === phase)
          .reduce((n, w) => n + w.messages + 3 * Math.floor(w.messages / 5), 0);
        assert.equal(m.requests, expected);
        assert.ok(m.requests > 0);
        if (phase === 'paced') assert.ok(m.retries <= m.requests * 0.01, 'Paced retries exceeded 1%');
      });
    }
    phase = name;
    started = now();
    meters = first.map(() => metrics());
  }
  async function send(i, body, duplicate = false) {
    const begin = now();
    let retries = 0;
    for (;;) {
      let result;
      try {
        result = await machine('agent', i, 'events', body);
      } catch (error) {
        const transient =
          error.message === 'unavailable' ||
          error.name === 'TimeoutError' ||
          ['ECONNRESET', 'UND_ERR_SOCKET'].includes(error.cause?.code);
        if (!transient || now() - begin >= 30000 || stop) throw error;
        if (cut && !promoted) interrupt++;
        await wait(Math.min(500, 50 * 2 ** Math.min(4, retries++)));
        continue;
      }
      const recovered = !duplicate && retries > 0 && result.duplicate === true;
      if (!recovered) assert.equal(result.duplicate, duplicate);
      meters[i].record(begin, retries, recovered);
      if (promoted && begin >= ready && !duplicate && !result.duplicate) first[i] ??= Math.ceil(now() - cut);
      return;
    }
  }
  function launch(tenant, interval) {
    const w = { prefix: String(1000 + workers.length), tenant, phase, messages: 0 };
    workers.push(w);
    return (async () => {
      while (!stop) {
        const before = now(),
          n = ++w.messages,
          failed = n % 5 === 0;
        const body = {
          id: w.prefix + String(n).padStart(12, '0'),
          traceId: randomUUID(),
          correlationId: randomUUID(),
          integrationId: 'erp',
          operation: 'confirm',
          attempt: 1,
          status: failed ? 'failed' : 'delivered',
          errorCode: failed ? 'TIMEOUT' : '',
          durationMs: 42,
          occurredAt: new Date().toISOString(),
        };
        await send(tenant, body);
        if (failed) {
          await send(tenant, body, true);
          const retry = {
            ...body,
            attempt: 2,
            status: 'delivered',
            errorCode: '',
            occurredAt: new Date().toISOString(),
          };
          await send(tenant, retry);
          await send(tenant, retry, true);
        }
        if (phase === 'paced') await wait(Math.max(0, interval - (now() - before)));
      }
    })();
  }
  const windowMs = seconds >= 600 ? 60000 : 5000;
  const heartbeat = setInterval(
    () => log({ progress: phase, ms: Math.round(now() - started), tenants: meters.map((m) => m.summary()) }),
    60000,
  );
  const controller = new AbortController();
  const delay = (ms) => wait(ms, undefined, { signal: controller.signal });
  async function runStage(tasks, schedule) {
    await Promise.all([
      schedule().then(() => {
        stop = true;
      }),
      ...tasks,
    ]);
  }
  try {
    stage('paced');
    await runStage(
      [33, 100, 333, 1000].map((interval, i) => launch(i, interval)),
      () => delay(seconds * 1000),
    );
    stage('peak');
    stop = false;
    const concurrency = [32, 8, 3, 1];
    const peak = concurrency.flatMap((count, i) => Array.from({ length: count }, () => launch(i, 0)));
    await runStage(peak, async () => {
      await delay(windowMs);
      const before = meters.map((m) => m.summary());
      assert.ok(before.every((m) => m.requests > 0));
      log({ beforeCut: before, ms: Math.round(now() - started), concurrency });
      cut = now();
      await promote(() => interrupt > 0);
      ready = now();
      promoted = true;
      await delay(windowMs);
    });
    stage('complete');
    log({
      publishers: peak.length,
      interrupted: interrupt,
      readyMs: Math.ceil(ready - cut),
      firstFreshMs: first,
    });
    assert.ok(interrupt > 0 && first.every((ms) => ms !== null && ms < 30000));
    await verifySoak(workers);
  } finally {
    controller.abort();
    clearInterval(heartbeat);
    stop = true;
  }
}
