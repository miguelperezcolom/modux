import type { ModuxModel } from '../model.js';

interface Node {
  id: string;
  kind: 'database' | 'topic' | 'broker';
  label: string;
}

interface Link {
  prefix: string;
  sourceId: string;
  targetId: string;
  kind: 'access' | 'flow';
}

/** The project has one implicit outbox broker. Named infrastructure is shared by
 * exact, trimmed name within its own namespace. No source element owns it. */
export function infrastructure(m: ModuxModel) {
  const nodes = new Map<string, Node>();
  const links: Link[] = [];
  function node(kind: Node['kind'], label: string): string {
    const key = kind === 'broker' ? 'outbox' : encodeURIComponent(label);
    const id = `infra:${kind}:${key}`;
    nodes.set(id, { id, kind, label });
    return id;
  }

  for (const service of m.services ?? []) {
    const database = service.database?.trim();
    if (database) links.push({ prefix: 'storage', sourceId: service.id, targetId: node('database', database), kind: 'access' });
    if (service.outboxEnabled) links.push({ prefix: 'outbox', sourceId: service.id, targetId: node('broker', 'Message broker'), kind: 'flow' });
  }

  const loose = (type: string) => (m.unownedElements ?? []).filter(e => e.type === type);
  const domainEvents = [...m.boundedContexts.flatMap(c => c.domainEvents ?? []), ...loose('domainEvents')];
  const integrationEvents = [...m.boundedContexts.flatMap(c => c.integrationEvents ?? []), ...loose('integrationEvents')];
  const applicationEvents = [...m.boundedContexts.flatMap(c => c.applicationEvents ?? []), ...loose('applicationEvents')];
  // Name-only references cannot distinguish two events of the same name.
  const eventByName = new Map<string, string | undefined>();
  for (const e of [...domainEvents, ...integrationEvents, ...applicationEvents])
    eventByName.set(e.name, eventByName.has(e.name) ? undefined : e.id);

  for (const e of [...domainEvents, ...integrationEvents]) {
    const topic = e.topicName?.trim();
    if (topic) links.push({ prefix: 'publishes', sourceId: e.id, targetId: node('topic', topic), kind: 'flow' });
  }
  for (const sub of m.subscriptions ?? []) {
    const topic = sub.topicName?.trim();
    if (topic && !sub.externalTableId) links.push({ prefix: 'consumes', sourceId: node('topic', topic), targetId: sub.id, kind: 'flow' });
  }
  return { nodes: [...nodes.values()], links, eventByName, domainEvents, integrationEvents };
}
