import { expect, it } from 'vitest';
import { validatePolicy } from '../../../../integration-hub/policy-contract.mjs';
import schema from '../model-schema.json';

it('keeps Integration Hub ID and latency boundaries aligned with the generated YAML schema', () => {
  const policy = schema.$defs.IntegrationPolicyEntity;
  expect([...policy.required].sort()).toEqual(['integrationId', 'owner', 'sloMs', 'source', 'target', 'version']);
  const { integrationId, sloMs } = policy.properties;
  const pattern = new RegExp(integrationId.pattern);
  const base = { source: 'CRS', target: 'PMS', version: 'v1', owner: 'Support' };
  for (const id of ['a', 'booking.search', '1booking', 'A'.repeat(120), 'A'.repeat(121)]) {
    for (const value of [0, 1, 86_400_000, 86_400_001]) {
      const check = () => validatePolicy({ ...base, id, sloMs: value });
      if (pattern.test(id) && value >= sloMs.minimum && value <= sloMs.maximum) expect(check).not.toThrow();
      else expect(check).toThrow();
    }
  }
});
