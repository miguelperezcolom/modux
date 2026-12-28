import { expect, it } from 'vitest';
import { itilControls, linkControls } from '../itil.js';

const generatedAt = '2026-03-01T10:00:00Z';
const now = Date.parse(generatedAt);
const target = { release: 'r1', revision: 'a'.repeat(40), serviceId: 'sales', environment: 'PROD', version: '1.3' };
const change = { ...target, changeId: 'CHG-24', record: 'CHG-1.yaml', type: 'NORMAL', risk: 'HIGH',
  activation: 'INACTIVE', incidents: ['INC-3'], review: 'PIR-1' };
const authorization = { decision: 'APPROVED', at: '2026-03-01T09:00:00.000000001Z', by: 'operator', reference: 'CAB-13' };
const receipt = { record: change.record, key: 'Paid amount', approvedBy: ['alex'], rolloutComplete: true };
const entry = { ...target, status: 'OBSERVED', observedAt: '2026-03-01T10:00:00+01:00', versions: ['1.3'],
  changes: [receipt, { ...receipt, key: 'Invoice status' }],
  review: { repository: 'demo/shop', pullRequest: 12, reviews: [{ login: 'Alex', reviewId: 55, submittedAt: generatedAt }] } };
const controls = (...changes: unknown[]) => itilControls(JSON.stringify({ schema: 'modux.itil/v1', changes }));
const report = (...entries: unknown[]) => JSON.stringify({ schema: 'modux.delivery/v1', maxAgeSeconds: 3600, generatedAt, entries });

it('keeps approval, authorization, activation and the observation distinct', () => {
  const rows = linkControls(controls(change, { ...change, environment: 'TEST' }), report(entry), now);
  expect(rows[0].control.authorization).toBeUndefined();
  expect(rows[0].control.activation).toBe('INACTIVE');
  expect(rows[0].evidence?.delivery.status).toBe('OBSERVED');
  expect(rows[0].evidence?.keys).toEqual(['Paid amount', 'Invoice status']);
  expect(rows[0].evidence?.approvers).toEqual(new Set(['alex']));
  expect(rows[0].evidence?.expires).toBe(now);
  expect(rows[1].evidence).toBeUndefined();
});

it('flags an observation before the authorization even within the same millisecond', () => {
  const [row] = linkControls(controls({ ...change, authorization }), report(entry), now);
  expect(row.before).toBe(true);
  expect(row.search).toContain('cab-13');
});

it('supports explicit denials, emergencies, pending and rolled back records without any deployment', () => {
  const [row] = linkControls(controls({ ...change, authorization: { ...authorization, decision: 'DENIED' },
    type: 'EMERGENCY', activation: 'ROLLED_BACK', rollbackTo: 'r0' }));
  expect(row.evidence).toBeUndefined();
  expect(row.control.authorization?.decision).toBe('DENIED');
  expect(row.search).toContain('r0');
});

it('never joins a deployment by label or ticket alone', () => {
  for (const patch of [{ revision: 'b'.repeat(40) }, { serviceId: 'billing' }, { environment: 'test' },
    { release: 'r2' }, { record: 'CHG-2.yaml' }, { version: '1.4' }]) {
    expect(linkControls(controls({ ...change, ...patch }), report(entry), now)[0].evidence).toBeUndefined();
  }
});

it('rejects duplicate controls, invalid combinations and malformed or conflicting evidence', () => {
  expect(() => controls(change, { ...change, changeId: 'CHG-22' })).toThrow();
  for (const patch of [{ release: 'bad/' }, { type: 'STANDARD' }, { risk: 'MIDDLE' }, { activation: 'UP' },
    { rollbackTo: 'r0' }, { activation: 'ROLLED_BACK' }, { incidents: ['1', '1'] }, { approved: true },
    { authorization: { ...authorization, decision: 'yes' } }, { authorization: { ...authorization, at: '2026-02-31T12:00Z' } }]) {
    expect(() => controls({ ...change, ...patch })).toThrow();
  }
  for (const invalid of [report(entry, entry), report({ ...entry, versions: ['1.4'] }),
    report({ ...entry, observedAt: '2029-01-01T11:00Z' }), report({ ...entry, changes: [receipt, receipt] })]) {
    expect(() => linkControls(controls(change), invalid, now)).toThrow();
  }
});
