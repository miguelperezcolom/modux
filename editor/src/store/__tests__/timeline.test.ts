import { describe, expect, it } from 'vitest';
import { matrix } from '../matrix.js';
import { project } from '../project.js';
import { targetsOf } from '../schema.js';
import { ModelStore } from '../store.js';
import { timeline, type Slice } from '../timeline.js';

const names = (x: { name: string }[]) => x.map((y) => y.name).join(',');
const tell = (s: Slice) => `${s.kind} ${s.what.name} | ${s.starters.map((x) => x.name + (x.when.length ? `(${x.when})` : '')).join(',')} | ${names(s.hears)} > ${names(s.leaves)}`;
const told = (model: unknown) => { const { slices, loose } = timeline(ModelStore.from(model as never)); return { slices: slices.map(tell), loose: names(loose) }; };

describe('timeline', () => {
  it('goes from who asks, through what it leaves, to what hears it, whatever the order of the files', () => {
    expect(told({
      boundedContexts: [{ id: 'sales', name: 'Sales', useCaseIds: ['ship', 'pay'], domainEventIds: ['paid', 'lost'] }],
      useCases: [
        { id: 'ship', name: 'Ship' },
        { id: 'pay', name: 'Pay', steps: [{ id: 's', operationId: 'op' }], scenarios: [{ id: 'sc', given: [{ eventId: 'lost' }] }] },
      ],
      aggregates: [{ id: 'order', name: 'Order', operations: [{ id: 'op', name: 'pay', emits: 'OrderPaid' }] }],
      domainEvents: [{ id: 'paid', name: 'OrderPaid' }, { id: 'lost', name: 'OrderLost' }],
      integrationEvents: [{ id: 'out', name: 'OrderPaidV1', sourceDomainEventId: 'paid' }],
      subscriptions: [{ id: 'sub', name: 'OnPaid', eventName: 'orderpaid', actions: [{ id: 'a', useCaseId: 'ship' }] }],
      projections: [{ id: 'pr', name: 'P', readModelId: 'rm', handlers: [{ id: 'h', domainEventId: 'paid' }] }],
      readModels: [{ id: 'rm', name: 'Orders', modelId: 'row' }],
      queryServices: [{ id: 'qs', name: 'Queries', operations: [{ id: 'list', name: 'list', outputModelId: 'row' }] }],
      pages: [{ id: 'page', name: 'Checkout', toolbarGroupIds: ['g'] }, { id: 'all', name: 'AllOrders', content: [{ id: 'c', queryOperationId: 'list' }] }],
      buttonGroups: [{ id: 'g', name: 'G', buttons: [{ id: 'b', useCaseId: 'pay' }] }],
    })).toEqual({ slices: [
      'command Pay | Checkout |  > OrderPaid,OrderPaidV1',
      'command Ship | OnPaid(OrderPaid) | OrderPaid > ',
      'read Orders | AllOrders | OrderPaid > ',
    ], loose: 'OrderLost' });
  });

  it('a process: its steps in order, its people, and what it announces at the end', () => {
    expect(told({
      roles: [{ id: 'boss', name: 'Boss' }],
      useCases: [{ id: 'close', name: 'Close' }, { id: 'check', name: 'Check' }],
      domainEvents: [{ id: 'asked', name: 'Asked' }],
      workflows: [{ id: 'wf', name: 'Opening', triggerEvent: 'Asked', onCompletionEventName: 'Opened', steps: [
        { id: 'one', targetUseCaseId: 'check' }, { id: 'two', targetUseCaseId: 'close', roleId: 'boss', dependsOnStepIds: ['one'] }] }],
    }).slices).toEqual([
      'command Check | Opening(Asked) | Asked > ',
      'command Close | Opening(Asked),Boss | Asked > ',
      'automation Opening |  | Asked > Opened',
    ]);
  });

  it('a flow that keeps what it hears is something to look at; one that only tells, something done on its own', () => {
    expect(told({ flows: [
      { id: 'f1', name: 'F1', archetype: 'MATERIALIZES', triggerEvent: 'Booked', readModelName: 'Today' },
      { id: 'f2', name: 'Mail', archetype: 'NOTIFIES', triggerEvent: 'Booked' }] }).slices)
      .toEqual(['read Today |  | Booked > ', 'automation Mail |  | Booked > ']);
  });

  it('the screen of an aggregate starts what it is born with, and shows its list', () => {
    expect(told({
      aggregates: [{ id: 'book', name: 'Book', modelId: 'm' }],
      uiAdapters: [{ id: 'ui', name: 'Desk', menuItems: [{ id: 'mi', aggregateId: 'book' }] }],
      useCases: [{ id: 'uc-eliminarBook', name: 'RemoveBook' }, { id: 'uc-crearBook', name: 'CreateBook' }, { id: 'lend', name: 'Lend', rowActionForAggregateId: 'book' }, { id: 'other', name: 'Other' }],
      queryServices: [{ id: 'q', name: 'Books', operations: [{ id: 'l', outputModelId: 'm' }] }],
    }).slices).toEqual(['command CreateBook | Desk |  > ', 'command RemoveBook | Desk |  > ', 'command Lend | Desk |  > ', 'command Other |  |  > ', 'read Books | Desk |  > ']);
  });

  it('a system that goes round in circles is told once, from where it is entered', () => {
    const on = (id: string, event: string, useCaseId: string) => ({ id, name: id, eventName: event, actions: [{ id: `${id}a`, useCaseId }] });
    const leaves = (id: string, event: string) => ({ id, name: id, steps: [{ id: `${id}s`, domainEventId: event }] });
    expect(told({
      useCases: [leaves('retry', 'E1'), leaves('fail', 'E2'), leaves('begin', 'E1')],
      domainEvents: [{ id: 'E1', name: 'E1' }, { id: 'E2', name: 'E2' }],
      subscriptions: [on('s1', 'E1', 'fail'), on('s2', 'E2', 'retry')],
    }).slices.map((s) => s.split(' ')[1])).toEqual(['begin', 'fail', 'retry']);
  });

  it('what a custom step says its code publishes is left by the use case, and drawn', () => {
    const model = {
      boundedContexts: [{ id: 'c', name: 'Loans', useCaseIds: ['find'], domainEventIds: ['late'] }],
      useCases: [{ id: 'find', name: 'FindLate', steps: [{ id: 's', type: 'Custom', publishesEventIds: ['late'], changesAggregateIds: ['loan'] }] }],
      aggregates: [{ id: 'loan', name: 'Loan' }], domainEvents: [{ id: 'late', name: 'LoanLate' }],
    };
    expect(told(model)).toEqual({ slices: ['command FindLate |  |  > LoanLate'], loose: '' });
    const store = ModelStore.from(model as never);
    expect(project(store).useCaseEmissions).toEqual([{ sourceId: 'find', domainEventId: 'late' }]);
    expect([...matrix(store, 'useCases', 'aggregates').marks.keys()]).toEqual(['find']);
  });

  it('what a custom step reads, changes and publishes is chosen among what it can be', () => {
    expect(targetsOf('publishesEventIds', 'UseCaseStepEntity').sort()).toEqual(['ApplicationEventEntity', 'DomainEventEntity', 'IntegrationEventEntity']);
    expect(targetsOf('changesAggregateIds', 'UseCaseStepEntity')).toEqual(['AggregateEntity']);
    expect(targetsOf('readsIds', 'UseCaseStepEntity')).toEqual(['AggregateEntity', 'ReadModelEntity', 'QueryServiceEntity']);
  });
});
