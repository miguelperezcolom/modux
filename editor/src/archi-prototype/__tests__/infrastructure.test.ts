import { describe, expect, it } from 'vitest';
import { project } from '../../store/project.js';
import { ModelStore } from '../../store/store.js';
import { catalogEntries } from '../catalog.js';
import { viewEdges } from '../view-edges.js';
import { modelLines } from '../view-lines.js';

describe('infrastructure in free-form views', () => {
  it('shares named resources and the outbox broker without merging unrelated kinds', () => {
    const s = new ModelStore();
    s.put('services', { id: 'one', database: ' sales/v1 ', outboxEnabled: true });
    s.put('services', { id: 'two', database: 'sales/v1', outboxEnabled: true });
    s.put('services', { id: 'three', database: '  ', outboxEnabled: false });
    s.put('subscriptions', { id: 'sub', topicName: 'sales/v1' });
    const m = project(s);
    const db = 'infra:database:sales%2Fv1';
    const broker = 'infra:broker:outbox';
    const topic = 'infra:topic:sales%2Fv1';
    expect(catalogEntries(m).filter(e => e.id.startsWith('infra:'))).toEqual([
      { id: db, kind: 'database', label: 'sales/v1' },
      { id: broker, kind: 'broker', label: 'Message broker' },
      { id: topic, kind: 'topic', label: 'sales/v1' },
    ]);
    const links = modelLines(m).filter(l => l.targetId.startsWith('infra:'));
    expect(links.map(l => [l.sourceId, l.targetId, l.kind])).toEqual([
      ['one', db, 'access'], ['one', broker, 'flow'], ['two', db, 'access'], ['two', broker, 'flow'],
    ]);
    expect(links.every(l => !l.remove)).toBe(true);
  });

  it('connects standalone integration events, their source and payload, and the subscriber', () => {
    const s = new ModelStore();
    s.put('boundedContexts', { id: 'sales', domainEventIds: ['paid'] });
    s.put('domainEvents', { id: 'paid', name: 'Paid', publishAsIntegrationEvent: true, topicName: 'payments' });
    s.put('models', { id: 'data', name: 'Payment' });
    s.put('integrationEvents', { id: 'wire', name: 'OrderPaid', sourceDomainEventId: 'paid', payloadModelId: 'data', topicName: ' payments ' });
    s.put('subscriptions', { id: 'sub', eventName: 'OrderPaid', topicName: 'payments' });
    const m = project(s);
    const topic = 'infra:topic:payments';
    const shown = new Map(catalogEntries(m).map(e => [e.id, null]));
    const edges = viewEdges(m, shown).map(l => [l.sourceId, l.targetId]);
    expect(edges).toEqual(expect.arrayContaining([
      ['paid', 'wire'], ['wire', 'data'], ['paid', topic], ['wire', topic], [topic, 'sub'], ['wire', 'sub'],
    ]));
  });

  it('does not infer topics or guess an event when a name is ambiguous', () => {
    const s = new ModelStore();
    s.put('boundedContexts', { id: 'sales' });
    s.put('domainEvents', { id: 'local', name: 'Paid', topicName: 'unused', publishAsIntegrationEvent: false });
    s.put('integrationEvents', { id: 'wire', name: 'Paid', boundedContextId: 'sales', topicName: ' ' });
    s.put('subscriptions', { id: 'sub', eventName: 'Paid' });
    s.put('subscriptions', { id: 'cdc', externalTableId: 'table', topicName: 'unused' });
    const m = project(s);
    expect(catalogEntries(m).filter(e => e.kind === 'topic')).toEqual([]);
    expect(modelLines(m).filter(l => l.targetId === 'sub')).toEqual([]);
  });
});
