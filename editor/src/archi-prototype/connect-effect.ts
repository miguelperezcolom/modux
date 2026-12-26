/** What choosing a meaning for a line does, read from the commands it would run: nothing is run. */
import type { ModuxCommand } from '../commands.js';

/** `access`: it changes who may do something. `drawing`: it is only told. `model`: it changes what is generated. */
export type Effect = 'access' | 'drawing' | 'model';

const ACCESS = new Set(['add-actor-use', 'add-actor-crud', 'add-actor-app', 'add-actor-agent', 'add-agent-use', 'add-agent-query',
  'add-agent-api', 'add-agent-api-operation', 'add-agent-external-use', 'add-agent-mcp', 'add-agent-gateway']);
const DRAWN = new Set(['add-archimate-relation', 'note-attach']);

export function effectOf(commands: readonly Pick<ModuxCommand, 'kind'>[]): Effect {
  if (commands.some((c) => ACCESS.has(c.kind))) return 'access';
  return commands.length && commands.every((c) => DRAWN.has(c.kind)) ? 'drawing' : 'model';
}
