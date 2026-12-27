import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { isDeepStrictEqual as same } from 'node:util';
import { parse } from 'yaml';

function check(value) {
  if (!value) throw new Error('inconsistent catalogue');
}

function text(value) {
  check(typeof value === 'string' && value.trim().length > 0);
  return value;
}

function names(values) {
  check(Array.isArray(values) && new Set(values).size === values.length);
  return values.map(text).sort();
}

function put(index, key, value) {
  check(!index.has(key));
  index.set(key, value);
}

function yaml(source) {
  return parse(text(source), { maxAliasCount: 0, uniqueKeys: true, logLevel: 'error' });
}

// Collect only the local component closure used by this operation. Preserve cyclic references as names.
function contract(spec, operation) {
  const components = new Map();
  function visit(node) {
    if (!node || typeof node !== 'object') return;
    if (Object.hasOwn(node, '$ref')) {
      const match = /^#\/components\/schemas\/([^/]+)$/.exec(text(node.$ref));
      check(match && Object.hasOwn(spec.components.schemas, match[1]));
      if (!components.has(match[1])) {
        const schema = spec.components.schemas[match[1]];
        components.set(match[1], schema);
        visit(schema);
      }
    }
    Object.values(node).forEach(visit);
  }
  const { summary, ...shape } = operation;
  visit(shape);
  return { shape, components };
}

function load(root) {
  const raw = readFileSync(join(root, 'governance', 'contract.json'), 'utf8');
  JSON.parse(raw); // Strict JSON syntax, then reject duplicate object keys with the YAML reader.
  const ledger = yaml(raw);
  check(ledger.contractVersion === 1 && Array.isArray(ledger.operations) && Array.isArray(ledger.retrieval));
  const agents = new Map(), apis = new Map(), servers = new Map(), offers = new Map();
  const dir = join(root, 'catalogue');
  for (const file of readdirSync(dir).sort()) {
    if (!/\.ya?ml$/.test(file)) continue;
    const entry = yaml(readFileSync(join(dir, file), 'utf8'));
    const id = text(entry.id);
    switch (entry.kind) {
      case 'agent':
        put(agents, id, { mcp: names(entry.mcp), rag: names(entry.rag), peers: names(entry.peers),
          output: entry.outputSchema });
        break;
      case 'mcp':
        check(entry.callerToken === 'EXCHANGE');
        put(servers, id, { url: text(entry.url), audience: text(entry.tokenAudience) });
        break;
      case 'apimcp': {
        const spec = yaml(entry.spec);
        check(entry.auth.type === 'TOKEN_EXCHANGE' && Array.isArray(entry.tools));
        const tools = new Map(), routes = new Set();
        for (const [path, methods] of Object.entries(spec.paths)) {
          for (const method of Object.keys(methods)) routes.add(method.toUpperCase() + ' ' + path);
        }
        for (const tool of entry.tools) {
          check(routes.delete(text(tool.operation)));
          put(tools, text(tool.toolName), tool);
        }
        check(tools.size > 0 && routes.size === 0);
        put(apis, id, { spec, tools, auth: entry.auth, baseUrl: text(entry.baseUrl) });
        break;
      }
      default: throw new Error('unknown generated entry');
    }
  }
  check(agents.size > 0);
  const links = new Set(), decisions = new Set();
  for (const row of ledger.operations) {
    const agent = text(row.agentId), useCase = text(row.useCaseId);
    const key = JSON.stringify([agent, useCase]);
    check(agents.has(agent) && !decisions.has(key));
    decisions.add(key);
    if (text(row.decision) !== 'ALLOW') continue;
    check(['COMMAND', 'QUERY'].includes(row.intent) && row.inputClassification === 'NONE' && row.outputClassification === 'NONE');
    const apiId = text(row.apiId), serverId = apiId.replace(/^api-/, 'mcp-');
    const api = apis.get(apiId), server = servers.get(serverId);
    check(agents.get(agent).mcp.includes(serverId) && server.url.endsWith('/' + apiId + '/mcp'));
    links.add(JSON.stringify([agent, serverId]));
    const tool = api.tools.get(text(row.toolName));
    check(api.tools.delete(row.toolName) && row.requiredRoles.length && same(names(tool.requiredRoles), names(row.requiredRoles)));
    const [method, path, ...extra] = text(tool.operation).split(' ');
    const version = text(row.apiVersion);
    check(!extra.length && path.startsWith('/' + version + '/'));
    const op = api.spec.paths[path][method.toLowerCase()];
    check(op.operationId === text(row.operationId) && op['x-modux-api-version'] === version
      && op['x-modux-intent'] === text(row.intent));
    put(offers, key, {
      agent, useCase, version, roles: names(row.requiredRoles),
      access: { scopes: names(row.requiredScopes ?? []), permission: row.permissionId ?? null, approvalRole: row.approvalRole ?? null, intent: row.intent,
        auth: api.auth, server, apiId, baseUrl: api.baseUrl },
      wire: { tool: row.toolName, operation: tool.operation, ...contract(api.spec, op) }
    });
  }
  for (const [agent, entry] of agents) {
    for (const server of entry.mcp) check(links.has(JSON.stringify([agent, server])));
    for (const peer of entry.peers) check(agents.has(peer));
  }
  for (const api of apis.values()) check(api.tools.size === 0);
  check(links.size === apis.size && links.size === servers.size);
  return { agents, offers };
}

function increased(from, to) {
  return /^v[0-9]+$/.test(from) && /^v[0-9]+$/.test(to) && BigInt(to.slice(1)) > BigInt(from.slice(1));
}

function compare(previous, next) {
  const changes = [];
  function report(kind, agent, useCase, blocking = true) {
    changes.push({ kind, agent, useCase, blocking });
  }
  for (const [agent, entry] of next.agents) {
    const old = previous.agents.get(agent);
    for (const grant of ['rag', 'peers']) {
      if (entry[grant].some(id => !old?.[grant].includes(id))) report(grant + '-grant-added', agent);
    }
    if (old && !same(old.output, entry.output)) report('agent-output-changed', agent);
  }
  for (const [key, current] of next.offers) {
    const old = previous.offers.get(key);
    const { agent, useCase } = current;
    if (!old) {
      report('grant-added', agent, useCase);
      continue;
    }
    if (!same(old.roles, current.roles)) report('roles-changed', agent, useCase);
    if (!same(old.access, current.access)) report('access-changed', agent, useCase);
    if (!same(old.wire, current.wire)) {
      if (increased(old.version, current.version)) report('version-increased', agent, useCase, false);
      else report('unversioned-operation-change', agent, useCase);
    }
  }
  for (const [key, old] of previous.offers) {
    if (!next.offers.has(key)) report('grant-removed', old.agent, old.useCase);
  }
  return changes.sort((a, b) => {
    const x = JSON.stringify(a), y = JSON.stringify(b);
    return x < y ? -1 : x > y ? 1 : 0;
  });
}

try {
  check(process.argv.length === 4);
  const changes = compare(load(process.argv[2]), load(process.argv[3]));
  process.exitCode = changes.some(change => change.blocking) ? 1 : 0;
  console.log(JSON.stringify({ changes }));
} catch {
  // Parse errors may include source text, prompts and private schema fragments.
  process.exitCode = 2;
  console.log(JSON.stringify({ error: 'Expected two complete generated baton/ directories with matching version 1 manifests and contracts.' }));
}
