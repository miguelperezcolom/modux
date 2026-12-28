import { test } from 'node:test';
import assert from 'node:assert/strict';
import { Client } from 'pg';
import { audit, duration } from '../preproduction/soak.mjs';

test('soak is opt-in and bounded', () => {
  assert.equal(duration(), 0);
  assert.equal(duration('7200'), 7200);
  for (const bad of ['', '0', '1.2', '9', '14401', 'NaN']) assert.throws(() => duration(bad));
});

test('audit rejects wrong owners, missing evidence, wrong status and unresolved incidents', async (t) => {
  const db = new Client();
  await db.connect();
  t.after(() => db.end());
  await db.query(`
    CREATE TEMP TABLE events(tenant text,id text,attempt int,data json);
    CREATE TEMP TABLE latest(tenant text,id text,status text,errorCode text,data json);
    CREATE TEMP TABLE incidents(status text);
    INSERT INTO incidents VALUES('resolved');
    INSERT INTO events SELECT 'lab0','1000'||lpad(n::text,12,'0'),1,
      json_build_object('attempt',1,'status',CASE WHEN n=5 THEN 'failed' ELSE 'delivered' END,
      'errorCode',CASE WHEN n=5 THEN 'TIMEOUT' ELSE '' END) FROM generate_series(1,5) n;
    INSERT INTO events VALUES('lab0','1000000000000005',2,'{"attempt":2,"status":"delivered","errorCode":""}');
    INSERT INTO latest SELECT tenant,id,'delivered','',data FROM events WHERE data->>'status'='delivered';
  `);
  const verify = () => audit(db, [{ prefix: '1000', tenant: 0, messages: 5 }]);
  await verify();
  for (const statement of [
    "UPDATE events SET tenant='lab1'",
    'DELETE FROM events WHERE attempt=2',
    "UPDATE latest SET status='failed'",
    "UPDATE incidents SET status='open'",
    'UPDATE events SET data=NULL WHERE attempt=1',
    "UPDATE events SET id='1000000000000006' WHERE attempt=2",
  ]) {
    await db.query('BEGIN');
    await db.query(statement);
    await assert.rejects(verify, assert.AssertionError);
    await db.query('ROLLBACK');
  }
});
