import { describe, expect, it } from 'vitest';
import type { ModuxCommand } from '../../commands.js';
import type { ModuxModel } from '../../model.js';
import { apply } from '../../store/apply.js';
import { project } from '../../store/project.js';
import { ModelStore } from '../../store/store.js';
import { catalogEntries } from '../catalog.js';
import { viewConnections } from '../view-connect.js';
import { detailRows, viewEdges } from '../view-edges.js';
import { domainOf, hostOf, lineRemoval } from '../view-lines.js';

/** A small shop with one of nearly everything a view can relate. */
function shop(): ModelStore {
  const s = new ModelStore();
  const put = (type: string, ...els: Record<string, unknown>[]) => els.forEach((el) => s.put(type, el as never));
  put('boundedContexts', { id: 'sales', name: 'Sales', aggregateIds: ['order'], useCaseIds: ['pay', 'list'], domainEventIds: ['paid'], uiAdapterIds: ['app'] }, { id: 'stock', name: 'Stock' });
  put('contextMapRelations', { id: 'whatever', sourceBoundedContextId: 'sales', targetBoundedContextId: 'stock', type: 'PARTNERSHIP' });
  put('aggregates', { id: 'order', name: 'Order', modelId: 'm-order', operations: [{ id: 'op', name: 'pay' }] });
  put('models', { id: 'm-order', name: 'OrderState', fields: [
    { id: 'f1', name: 'status', isEnum: true, enumId: 'status', validations: [{ id: 'v', type: 'NotNull' }] },
    { id: 'f2', name: 'lines', modelId: 'm-line', collection: true }] }, { id: 'm-line', name: 'Line', fields: [] }, { id: 'm-pay', name: 'Payment', fields: [] });
  put('enums', { id: 'status', values: [{ id: 'OPEN', name: 'OPEN' }] });
  put('domainEvents', { id: 'paid', name: 'Paid' });
  put('useCases', { id: 'pay', name: 'Pay', steps: [
    { id: 's1', type: 'CallAggregateOperation', aggregateId: 'order' }, { id: 's2', type: 'CallExternalUseCase', externalUseCaseId: 'charge' },
    { id: 's3', type: 'PublishDomainEvent', domainEventId: 'paid' }] }, { id: 'list', name: 'List', steps: [] });
  put('externalSystems', { id: 'bank', name: 'Bank', useCases: [{ id: 'charge', name: 'Charge' }] });
  put('uiAdapters', { id: 'app', name: 'Shop', menuItems: [{ id: 'm1', label: 'Orders', pageId: 'orders' }] });
  put('pages', { id: 'orders', name: 'Orders', route: '/orders', modelId: 'm-order' });
  put('uis', { id: 'ui', name: 'Web', boundedContextId: 'sales', path: '', appIds: ['app'] });
  put('services', { id: 'svc', name: 'shop', urlIds: ['www'], moduleIds: [] });
  put('uiShells', { id: 'shell', name: 'Front', serviceIds: ['svc'] });
  put('urls', { id: 'www', name: 'public', url: 'https://shop.acme.com/x' });
  put('domains', { id: 'acme', name: 'acme.com', records: [{ name: '@', type: 'MX', value: '10 mail.acme.com' }] }, { id: 'other', name: 'me.com', records: [] });
  return s;
}
const shown = (...ids: string[]) => new Map(ids.map((id) => [id, null]));
const between = (m: ModuxModel, a: string, b: string) => viewEdges(m, shown(a, b));

const trace = (s: ModelStore, from: string, to: string, choice: string) => {
  const commands: ModuxCommand[] = [];
  const label = new Map(catalogEntries(project(s)).map((e) => [e.id, e.label]));
  const found = viewConnections(project(s), { id: from, label: label.get(from)! }, { id: to, label: label.get(to)! }, (c) => commands.push(c), (p) => `${p}-new`);
  found.find((c) => c.id === choice)!.apply();
  commands.forEach((c) => apply(s, c));
  return project(s);
};

describe('what the model relates, a view draws', () => {
  it.each([
    ['pay', 'order', 'access'], ['pay', 'paid', 'triggering'], ['order', 'm-order', 'association'], ['m-order', 'status', 'association'],
    ['m-order', 'm-line', 'association'], ['app', 'orders', 'association'], ['orders', 'm-order', 'access'], ['app', 'ui', 'realization'],
    ['sales', 'ui', 'composition'], ['sales', 'app', 'composition'], ['shell', 'svc', 'aggregation'], ['svc', 'www', 'association'], ['acme', 'www', 'composition'],
  ])('%s → %s', (from, to, kind) => {
    expect(between(project(shop()), from, to)).toMatchObject([{ sourceId: from, targetId: to, kind }]);
  });
  it('draws what is inside an external system at the system', () => {
    expect(between(project(shop()), 'bank', 'pay')).toMatchObject([{ sourceId: 'bank', targetId: 'pay', kind: 'serving' }]);
  });
  it('gives every line of a view its own id', () => {
    const m = project(shop());
    const ids = viewEdges(m, shown(...catalogEntries(m).map((e) => e.id))).map((e) => e.id);
    expect(new Set(ids).size).toBe(ids.length);
  });
});

describe('deleting a line', () => {
  it.each([['pay', 'order'], ['pay', 'paid'], ['bank', 'pay'], ['app', 'orders'], ['orders', 'm-order'], ['app', 'ui'], ['shell', 'svc'], ['svc', 'www'], ['sales', 'stock']])(
    'takes %s → %s out of the model', (from, to) => {
      const s = shop();
      const [line] = between(project(s), from, to);
      const commands = lineRemoval(project(s), line.id)!;
      expect(commands.length).toBeGreaterThan(0);
      commands.forEach((c) => apply(s, c));
      expect(between(project(s), from, to)).toEqual([]);
    });
  it('refuses the ones that only follow from something else', () => {
    const m = project(shop());
    expect(lineRemoval(m, between(m, 'acme', 'www')[0].id)).toBeUndefined();
    expect(lineRemoval(m, between(m, 'order', 'm-order')[0].id)).toBeUndefined();
  });
});

describe('tracing a line', () => {
  it.each([
    ['app', 'list', 'menu-use-case'], ['orders', 'list', 'page-button'], ['list', 'm-line', 'uc-input'], ['m-line', 'status', 'field-enum'],
    ['m-line', 'm-pay', 'mapping'], ['orders', 'm-line', 'page-model'],
  ])('%s → %s (%s) ends up drawn', (from, to, choice) => {
    const s = shop();
    expect(between(project(s), from, to)).toEqual([]);
    expect(between(trace(s, from, to, choice), from, to).length).toBe(1);
  });
  it('means the same traced the other way round', () => {
    expect(between(trace(shop(), 'list', 'orders', 'page-button'), 'orders', 'list')).toMatchObject([{ sourceId: 'orders', label: 'List' }]);
  });
});

describe('a note', () => {
  it('is tied to anything, drawn, and untied', () => {
    const s = shop();
    apply(s, { kind: 'add-note', id: 'n', name: 'Ask finance' });
    const m = trace(s, 'order', 'n', 'note');
    expect(catalogEntries(m).find((e) => e.id === 'n')).toMatchObject({ kind: 'note', label: 'Ask finance' });
    const [line] = between(m, 'n', 'order');
    expect(line).toMatchObject({ sourceId: 'n', targetId: 'order', dashed: true });
    lineRemoval(m, line.id)!.forEach((c) => apply(s, c));
    expect(between(project(s), 'n', 'order')).toEqual([]);
  });
});

describe('what an open box lists', () => {
  it.each([
    ['m-order', ['status*: status', 'lines: Line[]']], ['order', ['status*: status', 'lines: Line[]', 'pay()']], ['status', ['OPEN']], ['orders', ['/orders', 'status', 'lines']],
    ['ui', ['/']], ['www', ['https://shop.acme.com/x']], ['acme', ['@ MX 10 mail.acme.com']], ['bank', ['Charge']],
  ])('%s', (id, rows) => expect(detailRows(project(shop()), id)).toEqual(rows));
});

describe('the domain an address hangs from', () => {
  it('is the longest declared one it ends in, whole labels only', () => {
    const m = { ...project(shop()), domains: [{ id: 'a', name: 'acme.com' }, { id: 'b', name: 'eu.acme.com' }] };
    expect(domainOf(m, 'https://shop.eu.acme.com')).toBe('b');
    expect(domainOf(m, 'https://notacme.com')).toBeUndefined();
    expect(hostOf('HTTPS://Shop.Acme.com:8443/x?y')).toBe('shop.acme.com');
  });
});
