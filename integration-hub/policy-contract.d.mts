export interface Policy {
  id: string;
  source: string;
  target: string;
  version: string;
  sloMs: number;
  owner: string;
  runbook: string;
}
export type GatewayPolicy = Omit<Policy, 'id' | 'runbook'> & { integrationId: string; runbook?: string };
export function validatePolicy(input: unknown): Policy;
export function policiesFromModel(model: unknown): Policy[];
