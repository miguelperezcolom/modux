import type { ${op.name}Request, ${op.name}Response } from "../../main.js";

// Return a response to implement this operation. A null result produces HTTP 501.
export async function handle(request: ${op.name}Request): Promise<${op.name}Response | null> {
  return null;
}
