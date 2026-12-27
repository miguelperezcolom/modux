import { expiryOptions } from '../workflow-step-panel.js';
import { describe, expect, it } from 'vitest';
import type { ModuxCommand } from '../../commands.js';
import type { ModuxModel } from '../../model.js';
import { t } from '../../i18n/index.js';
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

describe('what is inside an aggregate, and what is read from it, is drawn too', () => {
  const run = (s: ModelStore, ...commands: ModuxCommand[]) => commands.forEach((c) => apply(s, c));

  it('an invariant and an operation are boxes of their own, composed by their aggregate', () => {
    const s = shop();
    run(s, { kind: 'add-loose-element', id: 'inv', name: 'Paid once', elementType: 'invariant' }, { kind: 'adopt-loose-element', id: 'inv', ownerId: 'order' });
    const m = project(s);
    expect(catalogEntries(m).filter((e) => e.ownerId === 'order').map((e) => `${e.kind} ${e.label}`)).toEqual(['invariant Paid once', 'operation pay']);
    for (const id of ['inv', 'op']) expect(between(m, 'order', id)).toMatchObject([{ sourceId: 'order', targetId: id, kind: 'composition' }]);
    run(s, { kind: 'rename-element', type: 'invariant', id: 'inv', name: 'Never twice' });
    expect(s.get('aggregates', 'order')!.invariants).toMatchObject([{ id: 'inv', name: 'Never twice' }]);
  });

  it('a projection: the event it reacts to, the aggregate it reads and the read model it writes', () => {
    const s = shop();
    run(s, { kind: 'add-element', type: 'projections', id: 'proj', name: 'Orders' }, { kind: 'add-element', type: 'readModels', id: 'rm', name: 'OrderView' },
      { kind: 'set-element-context', type: 'readModels', id: 'rm', boundedContextId: 'sales' });
    trace(s, 'paid', 'proj', 'projection-event');
    trace(s, 'proj', 'order', 'projection-reads');
    trace(s, 'proj', 'rm', 'projection-writes');
    trace(s, 'rm', 'm-line', 'read-model-model');
    trace(s, 'paid', 'm-pay', 'event-model');
    expect(s.get('projections', 'proj')).toMatchObject({ sourceAggregateId: 'order', readModelId: 'rm', handlers: [{ domainEventId: 'paid' }] });
    const m = project(s);
    for (const [a, b] of [['paid', 'proj'], ['proj', 'order'], ['proj', 'rm'], ['rm', 'm-line'], ['paid', 'm-pay']])
      expect(between(m, a, b), `${a} - ${b}`).toHaveLength(1);
    lineRemoval(m, between(m, 'paid', 'm-pay')[0].id)!.forEach((c) => apply(s, c));
    expect(between(project(s), 'paid', 'm-pay')).toEqual([]);
  });

  it('a query: what it reads, and the page, the menu and the API that answer with it', () => {
    const s = shop();
    run(s, { kind: 'add-query-service', id: 'qs', name: 'Queries', boundedContextId: 'sales' }, { kind: 'add-query-operation', queryServiceId: 'qs', id: 'q', name: 'pending' },
      { kind: 'add-api', id: 'api', name: 'Api' }, { kind: 'add-api-operation', apiId: 'api', id: 'aop', name: 'PendingOrders' });
    trace(s, 'q', 'order', 'query-reads');
    trace(s, 'q', 'm-pay', 'query-input');
    trace(s, 'q', 'orders', 'page-listing');
    trace(s, 'app', 'q', 'menu-query');
    trace(s, 'aop', 'q', 'api-query');
    expect(s.get('queryServices', 'qs')!.operations).toEqual([{ id: 'q', name: 'pending', cardinality: 'Page', inputModelId: 'm-pay', outputModelId: 'm-order' }]);
    expect(s.get('apis', 'api')!.operations).toMatchObject([{ targetQueryServiceId: 'qs', targetQueryOperationId: 'q', httpMethod: 'GET', path: '/pending-orders', responseModelId: 'm-order' }]);
    const m = project(s);
    expect(catalogEntries(m).find((e) => e.id === 'q')).toMatchObject({ kind: 'query-operation', ownerId: 'qs' });
    for (const other of ['order', 'm-pay', 'orders', 'app', 'aop']) expect(between(m, 'q', other), other).toHaveLength(1);
    expect(between(m, 'qs', 'aop'), 'through its service when it is not on the view').toHaveLength(1);
    lineRemoval(m, between(m, 'q', 'aop')[0].id)!.forEach((c) => apply(s, c));
    expect(between(project(s), 'q', 'aop')).toEqual([]);
  });

  it('a process: its steps, their order, and the agent, the person or the use case that does each', () => {
    const s = shop();
    run(s, { kind: 'add-workflow', id: 'wf', name: 'Claim' } as ModuxCommand, ...['read', 'decide', 'pay-it'].map((id) => ({ kind: 'add-workflow-step', workflowId: 'wf', id, name: id }) as ModuxCommand),
      { kind: 'add-ai-agent', id: 'agent', name: 'Reader' } as ModuxCommand, { kind: 'add-actor', id: 'boss', name: 'Boss' } as ModuxCommand);
    trace(s, 'read', 'agent', 'step-agent');
    trace(s, 'agent', 'm-line', 'agent-output');
    trace(s, 'decide', 'boss', 'step-role');
    trace(s, 'pay-it', 'pay', 'step-use-case');
    trace(s, 'read', 'decide', 'step-order');
    expect(s.get('workflows', 'wf')!.steps).toMatchObject([{ id: 'read', agentId: 'agent' }, { id: 'decide', roleId: 'boss', dependsOnStepIds: ['read'] }, { id: 'pay-it', targetUseCaseId: 'pay' }]);
    expect(s.get('aiAgents', 'agent')!.outputModelId).toBe('m-line');
    const m = project(s);
    for (const [a, b] of [['read', 'agent'], ['agent', 'm-line'], ['decide', 'boss'], ['pay-it', 'pay'], ['read', 'decide']]) expect(between(m, a, b), `${a} - ${b}`).toHaveLength(1);
    expect(between(m, 'wf', 'agent'), 'the workflow alone says it too').toMatchObject([{ label: 'read' }]);
    lineRemoval(m, between(m, 'read', 'agent')[0].id)!.forEach((c) => apply(s, c));
    expect(between(project(s), 'read', 'agent')).toEqual([]);
  });

  it('an integration event: what it publishes, what it carries, who listens and what that does', () => {
    const s = shop();
    run(s, { kind: 'add-element', type: 'integrationEvents', id: 'ie', name: 'OrderPaid' }, { kind: 'add-element', type: 'subscriptions', id: 'sub', name: 'OnPaid' },
      { kind: 'set-element-context', type: 'integrationEvents', id: 'ie', boundedContextId: 'sales' }, { kind: 'set-element-context', type: 'subscriptions', id: 'sub', boundedContextId: 'stock' });
    trace(s, 'paid', 'ie', 'publish-as');
    trace(s, 'ie', 'm-pay', 'event-model');
    trace(s, 'ie', 'sub', 'subscribe');
    trace(s, 'sub', 'list', 'subscription-action');
    expect(s.get('integrationEvents', 'ie')).toMatchObject({ sourceDomainEventId: 'paid', payloadModelId: 'm-pay' });
    expect(s.get('subscriptions', 'sub')).toMatchObject({ eventName: 'OrderPaid', inputModelId: 'm-pay', actions: [{ type: 'CallUseCase', useCaseId: 'list' }] });
    expect(s.get('boundedContexts', 'stock')!.subscriptionIds).toEqual(['sub']);
    const m = project(s);
    for (const [a, b] of [['paid', 'ie'], ['ie', 'm-pay'], ['ie', 'sub'], ['sub', 'list'], ['stock', 'sub']]) expect(between(m, a, b), `${a} - ${b}`).toHaveLength(1);
  });

  it('of what type a field is, from its box; without it, from its model', () => {
    const s = shop();
    run(s, { kind: 'add-model-field', modelId: 'm-pay', fieldId: 'of', name: 'of', type: 'string' } as ModuxCommand);
    trace(s, 'of', 'm-line', 'field-type');
    expect(s.get('models', 'm-pay')!.fields).toMatchObject([{ id: 'of', modelId: 'm-line' }]);
    expect((s.get('models', 'm-pay')!.fields as { type?: string }[])[0].type ?? undefined, 'it is not a text any more').toBeUndefined();
    expect(between(project(s), 'of', 'm-line')).toHaveLength(1);
    expect(between(project(s), 'm-pay', 'm-line')).toMatchObject([{ label: 'of' }]);
    expect(viewEdges(project(s), shown('of', 'm-pay', 'm-line')).filter((e) => e.targetId === 'm-line')).toMatchObject([{ sourceId: 'of' }]);
  });

  it('several changes that are one event: what is joined, how it is translated and what is published', () => {
    const s = shop();
    run(s, { kind: 'add-element', type: 'eventAggregations', id: 'agg', name: 'WholeOrder' }, { kind: 'add-element', type: 'integrationEvents', id: 'ie', name: 'OrderPaid' },
      { kind: 'add-element', type: 'integrationEvents', id: 'later', name: 'OrderChanged' }, { kind: 'add-element', type: 'modelMappings', id: 'map', name: 'LineToLine' },
      { kind: 'add-external-table', id: 'orders-t', name: 'sales.orders', boundedContextId: 'bank' }, { kind: 'add-external-table', id: 'lines-t', name: 'sales.order_lines', boundedContextId: 'bank' },
      ...['agg', 'ie', 'later'].map((id) => ({ kind: 'set-element-context', type: id === 'agg' ? 'eventAggregations' : 'integrationEvents', id, boundedContextId: 'sales' }) as ModuxCommand));
    trace(s, 'orders-t', 'agg', 'join-one');
    trace(s, 'agg', 'lines-t', 'join-many');
    trace(s, 'paid', 'agg', 'join-one');
    trace(s, 'lines-t', 'm-line', 'table-model');
    trace(s, 'm-line', 'map', 'mapping-from');
    trace(s, 'map', 'agg', 'applies-agg-lines-t');
    trace(s, 'agg', 'ie', 'aggregation-complete');
    trace(s, 'agg', 'later', 'aggregation-changed');
    expect(s.get('eventAggregations', 'agg')).toMatchObject({ boundedContextId: 'sales', integrationEventId: 'ie', changedEventId: 'later', sources: [
      { name: 'orders', externalTableId: 'orders-t' }, { name: 'orderLines', externalTableId: 'lines-t', many: true, modelMappingId: 'map' }, { name: 'paid', eventId: 'paid' }] });
    let m = project(s);
    for (const [a, b] of [['orders-t', 'agg'], ['lines-t', 'agg'], ['paid', 'agg'], ['lines-t', 'm-line'], ['map', 'agg'], ['agg', 'ie'], ['agg', 'later'], ['sales', 'agg']]) expect(between(m, a, b), `${a} - ${b}`).toHaveLength(1);
    for (const [a, b] of [['map', 'agg'], ['lines-t', 'agg'], ['lines-t', 'm-line'], ['agg', 'later']]) {
      lineRemoval(m, between(m, a, b)[0].id)!.forEach((c) => apply(s, c));
      m = project(s);
      expect(between(m, a, b), `${a} - ${b}`).toEqual([]);
    }
    expect((s.get('eventAggregations', 'agg')!.sources as unknown[]).length).toBe(2);
  });

  it('the changes of a table: who listens to them, and how a row turns into what is known here', () => {
    const s = shop();
    run(s, { kind: 'add-element', type: 'subscriptions', id: 'sub', name: 'OnInvoice' }, { kind: 'add-element', type: 'modelMappings', id: 'map', name: 'RowToPayment' },
      { kind: 'add-element', type: 'projections', id: 'proj', name: 'Invoices' }, { kind: 'add-external-table', id: 'invoices', name: 'invoices', boundedContextId: 'bank' });
    trace(s, 'paid', 'sub', 'subscribe');
    trace(s, 'invoices', 'sub', 'subscribe-table');
    expect(s.get('subscriptions', 'sub')).toMatchObject({ externalTableId: 'invoices' });
    expect(s.get('subscriptions', 'sub')!.eventName ?? undefined, 'one thing or the other').toBeUndefined();
    trace(s, 'sub', 'pay', 'subscription-action');
    trace(s, 'sub', 'map', 'applies-sub-pay');
    trace(s, 'proj', 'map', 'projection-mapping');
    expect(s.get('subscriptions', 'sub')!.actions).toMatchObject([{ useCaseId: 'pay', modelMappingId: 'map' }]);
    expect(s.get('projections', 'proj')!.modelMappingId).toBe('map');
    let m = project(s);
    for (const [a, b] of [['invoices', 'sub'], ['sub', 'pay'], ['map', 'sub'], ['map', 'proj']]) {
      expect(between(m, a, b), `${a} - ${b}`).toHaveLength(1);
    }
    for (const [a, b] of [['map', 'sub'], ['sub', 'pay'], ['invoices', 'sub'], ['map', 'proj']]) {
      lineRemoval(m, between(m, a, b)[0].id)!.forEach((c) => apply(s, c));
      m = project(s);
      expect(between(m, a, b), `${a} - ${b}`).toEqual([]);
    }
  });

  it('a query searches text in the fields of its rows, and follows them when they are renamed', () => {
    const s = shop();
    run(s, { kind: 'add-element', type: 'models', id: 'm-book', name: 'Book' }, { kind: 'add-model-field', modelId: 'm-book', fieldId: 'title', name: 'title', type: 'string' } as ModuxCommand,
      { kind: 'add-model-field', modelId: 'm-book', fieldId: 'pages', name: 'pages', type: 'integer' } as ModuxCommand,
      { kind: 'add-element', type: 'queryServices', id: 'qs', name: 'Books' }, { kind: 'set-element-context', type: 'queryServices', id: 'qs', boundedContextId: 'sales' },
      { kind: 'add-query-operation', queryServiceId: 'qs', id: 'find', name: 'find' } as ModuxCommand);
    trace(s, 'find', 'm-book', 'query-output');
    trace(s, 'find', 'title', 'search-in');
    const offered: string[] = [];
    const ends = catalogEntries(project(s));
    const end = (id: string) => ends.find((e) => e.id === id)!;
    viewConnections(project(s), end('find'), end('pages'), () => {}).forEach((c) => offered.push(c.id));
    expect(offered, 'a number is not searched').not.toContain('search-in');
    run(s, { kind: 'set-model-field', modelId: 'm-book', fieldId: 'title', name: 'heading' } as ModuxCommand);
    expect(s.get('queryServices', 'qs')!.operations).toMatchObject([{ searchFields: [{ field: 'heading' }] }]);
    const drawn = between(project(s), 'find', 'title');
    expect(drawn).toHaveLength(1);
    lineRemoval(project(s), drawn[0].id)!.forEach((c) => apply(s, c));
    expect((s.get('queryServices', 'qs')!.operations as object[])[0]).not.toHaveProperty('searchFields');
  });

  it('a projection reads the table of somebody else, whole or change by change', () => {
    const s = shop();
    run(s, { kind: 'add-external-table', id: 'invoices', name: 'INVOICES', boundedContextId: 'bank' } as ModuxCommand, { kind: 'add-element', type: 'projections', id: 'proj', name: 'Invoices' });
    trace(s, 'proj', 'invoices', 'projection-table');
    expect(s.get('projections', 'proj')!.sourceExternalTableId).toBe('invoices');
    expect(between(project(s), 'proj', 'invoices')).toMatchObject([{ label: t('archi.edge.readsWhole') }]);
    run(s, { kind: 'set-element-field', type: 'externalSystems', id: 'bank', path: ['tables', 'invoices', 'changeCapture'], value: 'POSTGRES' });
    expect(between(project(s), 'proj', 'invoices')).toMatchObject([{ label: t('archi.edge.captures') }]);
  });

  it('an app lists and edits an aggregate from its menu', () => {
    const s = shop();
    trace(s, 'app', 'order', 'menu-aggregate');
    expect(s.get('uiAdapters', 'app')!.menuItems).toMatchObject([{ label: 'Orders' }, { label: 'Order', aggregateId: 'order' }]);
  });
});

describe('who uses what, seen from outside', () => {
  const outside = () => {
    const s = shop();
    s.put('systems', { id: 'web', name: 'Web shop' });
    s.put('roles', { id: 'clerk', name: 'Clerk' });
    s.put('archimateElements', { id: 'buyer', name: 'Buyer', concept: 'BusinessRole' });
    return s;
  };
  it.each([['buyer', 'web'], ['clerk', 'web'], ['buyer', 'svc'], ['web', 'bank']])('%s uses %s', (from, to) => {
    const m = trace(outside(), from, to, 'uses');
    expect(between(m, from, to)).toMatchObject([{ sourceId: from, targetId: to, kind: 'association', label: 'uses', markerEnd: 'open-arrow' }]);
  });
  it('a person is the one who uses, whichever way it is traced', () => {
    expect(between(trace(outside(), 'web', 'buyer', 'uses'), 'buyer', 'web')).toMatchObject([{ sourceId: 'buyer', targetId: 'web' }]);
  });
  it('is drawn at the part when the whole is around it', () => {
    const s = outside();
    trace(s, 'buyer', 'web', 'uses');
    const m = trace(s, 'buyer', 'svc', 'uses');
    const at = (w: number, x = 0) => ({ x, y: 0, w, h: w });
    expect(viewEdges(m, new Map([['buyer', at(50, -900)], ['web', at(600)], ['svc', at(200)]])).map((e) => e.targetId)).toEqual(['svc']);
    expect(viewEdges(m, new Map([['buyer', at(50, -900)], ['web', at(600)], ['svc', at(200, 900)]]))).toHaveLength(2);
  });
  it('is told once', () => {
    const s = outside();
    const m = trace(s, 'buyer', 'web', 'uses');
    const end = (id: string) => catalogEntries(m).find((e) => e.id === id)!;
    expect(viewConnections(m, end('buyer'), end('web'), () => {}).map((c) => c.id)).not.toContain('uses');
  });
});

it('reserves an expiry route, protects it from ordinary links and lets the user remove it independently', () => {
  const store = shop();
  store.put('workflows', { id: 'loan', name: 'Loan', steps: [
    { id: 'before' },
    { id: 'review', deadline: 'PT4H', timeoutStepId: 'expired', dependsOnStepIds: ['before'] },
    { id: 'approved', dependsOnStepIds: ['review'] },
    { id: 'expired' },
    { id: 'other', timeoutStepId: 'taken' },
    { id: 'taken' },
    { id: 'branch' },
  ] });
  store.put('workflowGateways', { id: 'gate', type: 'SPLIT', targetIds: ['branch'] });
  const model = project(store);
  const workflow = model.workflows![0];
  expect(expiryOptions(model, workflow, workflow.steps[1]).map(s => s.id)).toEqual(['expired', 'other']);
  const line = between(model, 'review', 'expired')[0];
  expect(line.label).toContain('PT4H');
  expect(() => apply(store, {
    kind: 'add-workflow-dependency', workflowId: 'loan', id: 'expired', dependsOnStepId: 'review',
  })).toThrow(t('store.workflow.timeoutOnly'));
  lineRemoval(model, line.id)!.forEach(c => apply(store, c));
  expect(between(project(store), 'review', 'expired')).toHaveLength(0);
  expect(between(project(store), 'review', 'approved')).toHaveLength(1);
  expect(project(store).workflows![0].steps[1].deadline).toBe('PT4H');
  apply(store, { kind: 'remove-workflow-step', workflowId: 'loan', id: 'taken' });
  expect(project(store).workflows![0].steps.find(s => s.id === 'other')?.timeoutStepId).toBeUndefined();
});

it('deleting a resolution keeps the requirement and its other resolver', () => {
  const store = shop();
  store.put('requirements', { id: 'r', name: 'Paid once', resolvedByIds: ['pay', 'list'] });
  const commands = lineRemoval(project(store), 'resolves:pay->r');
  expect(commands).toHaveLength(1);
  apply(store, commands![0]);
  expect(store.get('requirements', 'r')?.resolvedByIds).toEqual(['list']);
});

it('deletes a shared realization once, retaining other resolvers and distinct relations', () => {
  const store = shop();
  store.put('requirements', { id: 'r', name: 'Paid once', resolvedByIds: ['pay', 'list'] });
  const ends = { sourceId: 'pay', targetId: 'r' };
  const shown = new Map([['pay', null], ['r', null]]);
  for (const id of ['proof', 'other']) store.put('archimateRelations', { ...ends, id, type: 'realization' });
  store.put('archimateRelations', { ...ends, id: 'note', type: 'association' });
  const remove = (id: string) => lineRemoval(project(store), 'ar:' + id)!.forEach(c => apply(store, c));
  remove('note');
  expect(store.get('requirements', 'r')?.resolvedByIds).toEqual(['pay', 'list']);
  remove('other');
  expect(store.get('requirements', 'r')?.resolvedByIds).toEqual(['pay', 'list']);
  expect(viewEdges(project(store), shown).map(e => e.id)).toEqual(['ar:proof']);
  remove('proof');
  expect(viewEdges(project(store), shown)).toEqual([]);
  expect(store.get('requirements', 'r')?.resolvedByIds).toEqual(['list']);
});
