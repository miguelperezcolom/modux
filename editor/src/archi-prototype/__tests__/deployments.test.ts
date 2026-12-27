import { expect, it } from 'vitest';
import { deploymentMatrix, status } from '../deployments.js';

const target = { serviceId: 'sales', environment: 'PROD', observedAt: '2026-12-01T10:00:00Z', versions: ['1.2'] };
const read = (...deployments: unknown[]) => deploymentMatrix(['sales', 'billing'], JSON.stringify({
  environments: ['DEV', 'prod'], deployments,
}), ['PROD']);

it('distinguishes intent, unknown state and evidence of a stop', () => {
  expect(status({ desired: '1' })).toBe('UNKNOWN');
  expect(status({ desired: '1', versions: [] })).toBe('STOPPED');
  expect(status({ versions: ['1'] })).toBe('RUNNING');
  expect(status({ desired: '1', versions: ['1', '1'] })).toBe('MATCH');
  expect(status({ desired: '1', versions: ['1.0'] })).toBe('DRIFT');
  expect(status({ desired: '1', versions: ['1', '2'] })).toBe('MIXED');
});

it('keeps unobserved model services, exact labels and distinct versions', () => {
  const matrix = read(target,
    { serviceId: 'sales', environment: 'DEV', desired: '2' });
  expect(matrix.environments).toEqual(['PROD', 'DEV', 'prod']);
  expect(matrix.rows.get('billing')?.size).toBe(0);
  expect(matrix.rows.get('sales')?.get('PROD')).toEqual({ observedAt: target.observedAt, versions: target.versions });
  expect(status(matrix.rows.get('sales')!.get('DEV')!)).toBe('UNKNOWN');
});

it('shows once an environment two deployments of the model share', () => {
  const json = JSON.stringify({ environments: ['PROD'], deployments: [target] });
  expect(deploymentMatrix(['sales'], json, ['DEV', 'PROD', 'PROD']).environments).toEqual(['DEV', 'PROD']);
});

it('rejects duplicate targets and services outside the model', () => {
  expect(() => read({ ...target, versions: ['1', '1'] })).toThrow();
  expect(() => read({ ...target, environment: 'qa' })).toThrow();
  expect(() => read(target, { ...target, versions: [] })).toThrow();
  expect(() => read({ ...target, serviceId: 'warehouse' })).toThrow();
});

it('requires valid timestamps even when the observed list is empty', () => {
  for (const observedAt of [undefined, 'yesterday', '2026-02-30T12:00:00Z', '2026-12-01T10:00:00']) {
    expect(() => read({ ...target, versions: [], observedAt })).toThrow();
  }
  expect(() => read({ ...target, versions: [], observedAt: '2026-12-01T10:00:00+02:00' })).not.toThrow();
});

it('rejects malformed input instead of treating it as missing data', () => {
  for (const versions of [null, '1.2', [''], [1]]) expect(() => read({ ...target, versions })).toThrow();
  for (const json of ['{', '{}', '{"environments":[1],"deployments":[]}']) {
    expect(() => deploymentMatrix([], json)).toThrow();
  }
});
