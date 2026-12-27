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
