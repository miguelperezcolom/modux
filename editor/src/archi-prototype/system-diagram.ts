import type { CatalogEntry } from './catalog.js';

// Order follows the path from an entry point through behavior to storage and delivery.
export const diagramKinds = [
  'system', 'component', 'deployment', 'module', 'external-system', 'person',
  'ui-shell', 'ui-app', 'ui', 'page', 'mockup', 'menu-item',
  'api', 'api-operation', 'proxy-api', 'gateway', 'usecase', 'policy',
  'service', 'aggregate', 'operation', 'entity', 'value-object',
  'process', 'workflow', 'workflow-step', 'saga', 'scheduler', 'etl-flow',
  'event', 'integration-event', 'event-aggregation', 'subscription',
  'projector', 'read-model', 'query-service', 'database', 'broker', 'topic',
  'external-table', 'content-store', 'url', 'dns-domain', 'identity-provider',
];

export function diagramChoices(entries: CatalogEntry[], existing: Set<string>, query: string) {
  const match = query.trim().toLowerCase();
  const byKind = new Map<string, CatalogEntry[]>();
  for (const entry of entries) {
    if (existing.has(entry.id) || !entry.label.toLowerCase().includes(match)) continue;
    if (!byKind.has(entry.kind)) byKind.set(entry.kind, []);
    byKind.get(entry.kind)!.push(entry);
  }
  return diagramKinds.flatMap(kind => {
    const items = byKind.get(kind);
    return items ? [{ kind, items }] : [];
  });
}

export function isInfrastructure(kind: string) {
  return ['database', 'broker', 'topic'].includes(kind);
}

/** Starting selections only. A viewpoint never removes a box or edits the underlying model. */
export const viewpoints = {
  journey: ['person', 'ui-shell', 'ui-app', 'ui', 'page', 'usecase', 'process', 'workflow', 'workflow-step'],
  domain: ['component', 'aggregate', 'entity', 'value-object', 'service', 'usecase', 'event', 'policy', 'saga', 'projector', 'read-model'],
  integration: ['external-system', 'api', 'api-operation', 'gateway', 'proxy-api', 'usecase', 'event', 'integration-event', 'subscription', 'topic', 'projector'],
  operations: ['deployment', 'module', 'database', 'broker', 'topic', 'url', 'dns-domain', 'content-store', 'identity-provider'],
} as const;

export const viewpointPreference = 'modux.diagram.kinds.v1';

export function savedKinds(text: string | null): Set<string> {
  try {
    const value: unknown = JSON.parse(text ?? '[]');
    return new Set(Array.isArray(value) ? diagramKinds.filter(kind => value.includes(kind)) : []);
  } catch {
    return new Set();
  }
}
