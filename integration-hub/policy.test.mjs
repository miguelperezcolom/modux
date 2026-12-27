import { mkdtempSync, rmSync, symlinkSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { policiesFromModel, validatePolicy } from './policy.mjs';

const input = { id: 'booking.search', source: 'CRS', target: 'PMS', version: '1.0.0', owner: 'Support', sloMs: 200 };
const gateway = integrationId => {
  const { id, ...fields } = input;
  return { id: '123-' + id, authBearerToken: 'private-marker', baseUrl: 'https://private.invalid',
    integrationPolicy: { integrationId, ...fields } };
};
const cli = value => spawnSync(process.execPath, [fileURLToPath(new URL('./policy.mjs', import.meta.url)), '-'],
  { input: value, encoding: 'utf8' });

test('normalizes labels, keeps a plain runbook reference and accepts existing gateway IDs separately', () => {
  assert.deepEqual(validatePolicy({ ...input, owner: ' Support ' }), { ...input, runbook: '' });
  assert.equal(validatePolicy({ ...input, runbook: 'OPS/BOOKING-1' }).runbook, 'OPS/BOOKING-1');
  assert.deepEqual(policiesFromModel(gateway(input.id)), [validatePolicy(input)]);
});

test('rejects missing fields, out-of-range SLOs, links, multiline labels and additional fields', () => {
  for (const key of Object.keys(input)) assert.throws(() => validatePolicy({ ...input, [key]: undefined }));
  for (const sloMs of [0, -1, 0.1, 86400001, NaN, '500']) assert.throws(() => validatePolicy({ ...input, sloMs }));
  for (const invalid of [{ id: '123' }, { id: 'x'.repeat(121) }, { version: ' ' }, { owner: 'x\ny' },
    { target: 'https://private.invalid' }, { runbook: 'javascript:alert(1)' }, { token: 'private-marker' }]) {
    assert.throws(() => validatePolicy({ ...input, ...invalid }));
  }
});

test('exports a sorted allowlist from JSON without operational secrets or unconfigured gateways', () => {
  const result = cli(JSON.stringify({ gateways: [gateway('z'), { id: 'legacy' }, gateway('a')] }));
  assert.equal(result.status, 0);
  assert.deepEqual(JSON.parse(result.stdout), ['a', 'z'].map(id => ({ ...input, id, runbook: '' })));
  assert.equal(result.stderr, '');
});

test('fails the whole export without leaking model text on malformed, duplicate or incomplete data', () => {
  for (const source of ['{ private-marker', '{"gateways":[]}', JSON.stringify({ gateways: [gateway('a'), gateway(' a ')] }),
    JSON.stringify({ gateways: [gateway('a'), { id: 'second', integrationPolicy: { token: 'private-marker' } }] })]) {
    const result = cli(source);
    assert.equal(result.status, 1);
    assert.equal(result.stdout, '');
    assert.doesNotMatch(result.stderr, /private-marker/);
  }
});

test('invoking the CLI via a symbolic link still exports policies', t => {
  const dir = mkdtempSync(join(tmpdir(), 'modux-policy-'));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  const link = join(dir, 'export.mjs');
  symlinkSync(fileURLToPath(new URL('./policy.mjs', import.meta.url)), link);
  const result = spawnSync(process.execPath, [link, '-'], {
    input: JSON.stringify(gateway(input.id)), encoding: 'utf8',
  });
  assert.equal(result.status, 0);
  assert.deepEqual(JSON.parse(result.stdout), [validatePolicy(input)]);
});
