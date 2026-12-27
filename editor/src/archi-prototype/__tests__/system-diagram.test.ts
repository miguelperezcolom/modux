import { expect, it } from 'vitest';
import { diagramChoices } from '../system-diagram.js';
import { catalogEntries } from '../catalog.js';
import { project } from '../../store/project.js';
import { ModelStore } from '../../store/store.js';

it('offers the remaining system elements by type, independently of catalog order', () => {
  const store = ModelStore.from({
    services: [{ id: 'sales', name: 'Sales', database: 'Orders' }],
    aggregates: [{ id: 'order', name: 'Order' }, { id: 'item', name: 'Order item' }],
    uiAdapters: [{ id: 'shop', name: 'Order screen' }],
    projections: [{ id: 'totals', name: 'Daily totals' }],
    apis: [{ id: 'orders', name: 'Orders API' }],
    processes: [{ id: 'payment', name: 'Payment' }],
    useCases: [{ id: 'pay', name: 'Pay' }],
    domainEvents: [{ id: 'paid', name: 'Paid', publishAsIntegrationEvent: true, topicName: 'payments' }],
  });
  const entries = catalogEntries(project(store));
  const groups = diagramChoices(entries, new Set(), '');
  expect(groups.map(g => g.kind)).toEqual([
    'deployment', 'ui-app', 'api', 'usecase', 'aggregate', 'process', 'event', 'projector', 'database', 'topic',
  ]);
  expect(diagramChoices(entries, new Set(['order', 'shop']), ' ORDER ')
    .flatMap(g => g.items.map(i => i.id))).toEqual(['orders', 'item', 'infra:database:Orders']);
  expect(diagramChoices(entries, new Set(entries.map(e => e.id)), '')).toEqual([]);
});
