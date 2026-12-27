// Shared by the visual editor and the Hub. Never spread a gateway into the export.
const keys = new Set(['id', 'source', 'target', 'version', 'sloMs', 'owner', 'runbook']);
const identifier = /^[A-Za-z][A-Za-z0-9_.-]{0,119}$/;

function record(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

export function validatePolicy(input) {
  if (!record(input) || Object.keys(input).some(key => !keys.has(key))) {
    throw new Error('Expected only Integration Hub policy fields.');
  }
  function text(key, pattern, hint) {
    const raw = input[key];
    if (typeof raw !== 'string' || /[\p{Cc}\p{Cf}]/u.test(raw) || !pattern.test(raw.trim())) {
      throw new Error(`${key}: ${hint}`);
    }
    return raw.trim();
  }
  const id = text('id', identifier, 'Start with a letter. Use letters, numbers, dots, underscores or dashes (max 120).');
  const label = key => text(key, /^[\p{L}\p{N}][\p{L}\p{M}\p{N} ._()-]{0,119}$/u,
    'Enter a short display name (max 120), without URLs or contact details.');
  const source = label('source');
  const target = label('target');
  const version = text('version', /^[A-Za-z0-9][A-Za-z0-9._+-]{0,63}$/, 'Use a version such as 1.2.0 or v1 (max 64).');
  const { sloMs } = input;
  if (!Number.isInteger(sloMs) || sloMs < 1 || sloMs > 86400000) {
    throw new Error('sloMs: Enter a whole number between 1 and 86400000.');
  }
  const owner = label('owner');
  const runbook = input.runbook === undefined || input.runbook === '' ? '' :
    text('runbook', /^[\p{L}\p{N}][\p{L}\p{M}\p{N} ._()/-]{0,159}$/u,
      'Use a plain document reference such as OPS/BOOKING-1 (max 160).');
  return { id, source, target, version, sloMs, owner, runbook };
}

/** A single gateway file or a complete JSON catalog. Skip only gateways without a policy. */
export function policiesFromModel(model) {
  if (!record(model)) throw new Error('Expected a gateway or catalog object.');
  const gateways = Object.hasOwn(model, 'gateways') ? model.gateways : [model];
  if (!Array.isArray(gateways)) throw new Error('Expected a gateways array.');
  const seen = new Set();
  const result = [];
  for (const gateway of gateways) {
    if (!record(gateway) || typeof gateway.id !== 'string' || !gateway.id.trim()) {
      throw new Error('Expected a gateway with a model ID.');
    }
    const policy = gateway.integrationPolicy;
    if (policy == null) continue;
    if (!record(policy) || Object.hasOwn(policy, 'id')) throw new Error('Expected an integrationPolicy with an integrationId.');
    const { integrationId, ...settings } = policy;
    const entry = validatePolicy({ id: integrationId, ...settings });
    if (seen.has(entry.id)) throw new Error('Duplicate integration ID. Assign a unique ID to each gateway.');
    seen.add(entry.id);
    result.push(entry);
  }
  if (!result.length) throw new Error('No gateway has an integration policy.');
  return result.sort((a, b) => a.id < b.id ? -1 : a.id > b.id ? 1 : 0);
}
