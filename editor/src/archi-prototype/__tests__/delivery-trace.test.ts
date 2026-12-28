import { expect, it } from 'vitest';
import { deliveryTrace } from '../delivery-trace.js';
import { deploymentMatrix } from '../deployments.js';

const generatedAt = '2026-12-01T10:00:00.123456Z';
const observedAt = '2026-12-01T10:59:00.123456+01:00';
const now = Date.parse(generatedAt);
const snapshot = { serviceId: 'sales', environment: 'PROD', observedAt, versions: ['1.2'], source: 'delivery' };
const change = { record: 'CHG-1.yaml', key: 'service Sales: removed operation', approvedBy: ['Alex'], rolloutComplete: false };
const review = { repository: 'demo/shop', pullRequest: 12, reviews: [{ login: 'alex', reviewId: 55, submittedAt: generatedAt }] };
const entry = { ...snapshot, release: 'r1', revision: 'a'.repeat(40), version: '1.2', changes: [change], status: 'OBSERVED' };
function read(entries: unknown[], deployments: unknown[] = [snapshot], extra = {}) {
  const matrix = deploymentMatrix(['sales', 'jobs'], JSON.stringify({ environments: ['PROD', 'DEV'], deployments }));
  return deliveryTrace(JSON.stringify({ schema: 'modux.delivery/v1', generatedAt, maxAgeSeconds: 60, entries, ...extra }), matrix, now);
}

it('uses actual versions, keeps an incomplete rollout separate and warns on later reviews', () => {
  const row = read([{ ...entry, review }], [{ ...snapshot, desired: '2' }]).rows[0];
  expect(row).toMatchObject({ status: 'OBSERVED', expires: now, beforeReview: true, change, entry: { review } });
});

it('checks release-level reviewers across services with distinct versions', () => {
  const second = { ...snapshot, serviceId: 'jobs', versions: ['2'] };
  const jobs = { ...entry, ...second, version: '2', changes: [{ ...change, key: 'event New', approvedBy: ['Sam'] }] };
  const both = { ...review, reviews: [...review.reviews, { login: 'sam', reviewId: 56, submittedAt: observedAt }] };
  expect(read([{ ...entry, review: both }, { ...jobs, review: both }], [snapshot, second]).rows).toHaveLength(2);
  expect(() => read([{ ...entry, review }, { ...jobs, review }], [snapshot, second])).toThrow();
  expect(() => read([{ ...entry, review: both }, jobs], [snapshot, second])).toThrow();
});

it('requires ambiguity when a version is reused, without contaminating another environment', () => {
  const other = { ...entry, release: 'r2', revision: 'b'.repeat(40) };
  expect(() => read([entry, other])).toThrow();
  const dev = { ...snapshot, environment: 'DEV' };
  const rows = read([{ ...entry, status: 'AMBIGUOUS' }, { ...other, status: 'AMBIGUOUS' },
    { ...entry, ...dev }], [snapshot, dev]).rows;
  expect(rows.map(r => r.status)).toEqual(['AMBIGUOUS', 'AMBIGUOUS', 'OBSERVED']);
});

it('distinguishes no observation, no replicas, mixed versions, drift and expiry', () => {
  for (const [status, versions] of [['STOPPED', []], ['MIXED', ['1.2', '2']], ['DRIFT', ['2']]] as const) {
    expect(read([{ ...entry, versions, status }], [{ ...snapshot, versions }]).rows[0].status).toBe(status);
  }
  expect(read([{ ...entry, versions: undefined, observedAt: undefined, source: undefined, status: 'UNKNOWN' }], []).rows[0].status).toBe('UNKNOWN');
  const stale = { ...snapshot, observedAt: '2026-12-01T09:59:00.123455Z' };
  expect(read([{ ...entry, ...stale, status: 'STALE' }], [stale]).rows[0].status).toBe('STALE');
  expect(() => read([{ ...entry, ...stale }], [stale])).toThrow();
});

it('does not trust arbitrary status, stale files, unexpected targets or future evidence', () => {
  for (const patch of [{ serviceId: 'jobs' }, { serviceId: 'removed' }, { environment: 'DEV' },
    { versions: [] }, { version: '1.3' }, { observedAt: generatedAt }, { source: 'other' },
    { status: 'MATCH' }, { revision: 'abc' }, { changes: [change, change] },
    { changes: [{ ...change, approvedBy: [] }] }, { review: { ...review, reviews: [] } }]) {
    expect(() => read([{ ...entry, ...patch }])).toThrow();
  }
  expect(() => read([entry, entry])).toThrow();
  const future = { ...snapshot, observedAt: '2026-12-01T10:00:01Z' };
  expect(() => read([{ ...entry, ...future }], [future])).toThrow();
  for (const patch of [{ generatedAt: future.observedAt }, { schema: 'other' }, { maxAgeSeconds: 0 }]) {
    expect(() => read([entry], [snapshot], patch)).toThrow();
  }
});
