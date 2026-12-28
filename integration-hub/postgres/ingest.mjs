import { Problem, identifier, prepareEvent, transactions } from '../hub.mjs';

// The tenant advisory lock is already held. Only genuinely new, successful first
// attempts can use this path. Preserve the canonical text in both JSON columns.
// The final SELECT returns only IDs written by this statement.
const insertNew = (single) => `
  WITH added AS (
    INSERT INTO events(tenant,id,attempt,integrationId,occurredAt,data)
    SELECT $1,x.id,1,x.gateway,x.at,x.body::json
    FROM ${
      single
        ? '(VALUES ($2::text,$3::text,$4::text,$5::text))'
        : 'unnest($2::text[], $3::text[], $4::text[], $5::text[])'
    } x(id,gateway,at,body)
    WHERE NOT EXISTS (SELECT 1 FROM event_fingerprints f WHERE f.tenant=$1 AND f.id=x.id AND f.attempt=1)
      AND NOT EXISTS (SELECT 1 FROM latest l WHERE l.tenant=$1 AND l.id=x.id)
    ON CONFLICT (tenant,id,attempt) DO NOTHING
    RETURNING tenant,id,integrationId,data
  )
  INSERT INTO latest(tenant,id,integrationId,status,errorCode,data)
  SELECT tenant,id,integrationId,'delivered','',data FROM added
  RETURNING id`;

const insertOne = insertNew(true);
const insertMany = insertNew(false);

async function delivered(client, now, items, drive) {
  const valid = [];
  const results = items.map(({ p, input }) => {
    try {
      valid.push({ ...prepareEvent(p, input, now), p, input });
      return { duplicate: false };
    } catch (error) {
      if (!(error instanceof Problem)) throw error;
      return error;
    }
  });
  if (!valid.length) return results;
  const tenant = valid[0].t;
  const first = valid[0];
  const { rows } =
    valid.length === 1
      ? await client.query(insertOne, [tenant, first.e.id, first.g, first.at, first.data])
      : await client.query(insertMany, [
          tenant,
          valid.map((x) => x.e.id),
          valid.map((x) => x.g),
          valid.map((x) => x.at),
          valid.map((x) => x.data),
        ]);
  const fresh = new Set(rows.map((r) => r.id));
  const engine = transactions(now);
  const recovered = new Map(),
    gateways = new Set();
  let i = 0;
  for (const [index, result] of results.entries()) {
    if (result instanceof Problem) continue;
    const { p, input, e, g, at } = valid[i++];
    if (!fresh.has(e.id)) {
      // Existing attempts go through the ordinary duplicate, fingerprint and
      // conflict checks. They cannot advance a recovery watermark.
      try {
        results[index] = await drive(client, engine.ingest(p, input));
      } catch (error) {
        if (!(error instanceof Problem)) throw error;
        results[index] = error;
      }
      continue;
    }
    // A brand new managed ID cannot clear an existing fault. Only
    // observation watermarks can recover a different ID.
    if (!p.managed.includes(g)) {
      gateways.add(g);
      const key = JSON.stringify([g, e.operation]);
      if (!recovered.has(key) || recovered.get(key).at < at)
        recovered.set(key, { g, operation: e.operation, at });
    }
  }
  for (const { g, operation, at } of recovered.values())
    await drive(client, engine.recover(tenant, g, operation, at));
  for (const g of gateways) await drive(client, engine.resolveIncidents(tenant, g));
  return results;
}

// One active ingest per tenant per process, so waiters do not occupy pool
// connections. Across processes the PostgreSQL transaction lock remains authoritative.
export function submissions(scoped, drive) {
  const lanes = new Map();
  let closing = false;
  async function drain(tenant, lane) {
    while (lane.waiting.length) {
      const ids = new Set();
      const items = [];
      while (items.length < 32 && lane.waiting.length) {
        const { input } = lane.waiting[0];
        if (input?.attempt !== 1 || input.status !== 'delivered' || ids.has(input.id)) break;
        ids.add(input.id);
        items.push(lane.waiting.shift());
      }
      const fast = items.length > 0;
      if (!fast) items.push(lane.waiting.shift());
      for (const item of items) clearTimeout(item.timer);
      try {
        const results = await scoped(tenant, false, async (client, now) => {
          if (fast) return delivered(client, now, items, drive);
          return [await drive(client, transactions(now).ingest(items[0].p, items[0].input))];
        });
        // Only acknowledge after the shared commit, including synchronous replication.
        items.forEach((item, index) => {
          const outcome = results[index];
          if (outcome instanceof Problem) item.reject(outcome);
          else item.resolve(outcome);
        });
      } catch (error) {
        for (const item of items) item.reject(error);
      }
    }
    lanes.delete(tenant);
  }
  function ingest(p, input) {
    const tenant = p.tenant;
    if (!identifier(tenant)) return Promise.reject(new Problem(400, 'Invalid tenant'));
    if (p.role !== 'agent') return Promise.reject(new Problem(403, 'Role required: agent'));
    let lane = lanes.get(tenant);
    if (closing || lane?.waiting.length >= 256) return Promise.reject(new Problem(503, 'Hub busy'));
    if (!lane) {
      lane = { waiting: [] };
      lanes.set(tenant, lane);
    }
    return new Promise((resolve, reject) => {
      // Snapshot the flat event and its authenticated scope before queueing.
      const item = {
        p: { ...p, managed: [...(p.managed ?? [])] },
        input: input && typeof input === 'object' && !Array.isArray(input) ? { ...input } : input,
        resolve,
        reject,
      };
      lane.waiting.push(item);
      item.timer = setTimeout(() => {
        const pos = lane.waiting.indexOf(item);
        if (pos !== -1) {
          lane.waiting.splice(pos, 1);
          reject(new Problem(503, 'Hub busy'));
        }
      }, 3000);
      if (!lane.task) lane.task = drain(tenant, lane);
    });
  }
  async function stop() {
    closing = true;
    await Promise.all([...lanes.values()].map((lane) => lane.task));
  }
  return { ingest, stop };
}
