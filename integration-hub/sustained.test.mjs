import assert from 'node:assert/strict';
import test from 'node:test';
import { measuredSender, mixSeconds } from './preproduction/sustained.mjs';

test('lost acknowledgements preserve the body and count towards the retry budget', async () => {
  const submitted = [];
  const sender = measuredSender(async (...args) => {
    submitted.push(JSON.stringify(args));
    if (submitted.length < 3) throw Object.assign(Error('unavailable'), { proxy: submitted.length === 1 });
    return { duplicate: true };
  });
  await sender.submit(1, { id: 'one', attempt: 2 });
  assert.equal(submitted.length, 3);
  assert.equal(new Set(submitted).size, 1);
  assert.deepEqual(sender.stats, {
    transportRetries: 2,
    proxyRetries: 1,
    hubRetries: 1,
    recoveredAcknowledgements: 1,
  });
  sender.check(200);
  assert.throws(() => sender.check(199), /exceeded/);
});

test('reject unexpected duplicates, permanent errors and exhausted retries', async () => {
  await assert.rejects(
    measuredSender(async () => ({ duplicate: true })).submit(0, {}),
    assert.AssertionError,
  );
  for (const [message, retries] of [
    ['denied', 0],
    ['unavailable', 3],
  ]) {
    const sender = measuredSender(async () => {
      throw Error(message);
    });
    await assert.rejects(sender.submit(0, {}), { message });
    assert.equal(sender.stats.transportRetries, retries);
  }
});

test('validate duration before starting the browser or sending events', () => {
  assert.equal(mixSeconds(), 5);
  assert.equal(mixSeconds('1'), 1);
  assert.equal(mixSeconds('300'), 300);
  for (const value of ['', '0', '1.2', '301', 'NaN']) assert.throws(() => mixSeconds(value), /HUB_LAB/);
});
