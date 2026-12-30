import type { ${op.name}Request } from "../../../main.js";

// Developer-owned. Keep checks pure and deterministic. Return null for unknown rule IDs.
export function check(ruleId: string, candidate: ${op.name}Request): boolean | null {
  return null;
}
