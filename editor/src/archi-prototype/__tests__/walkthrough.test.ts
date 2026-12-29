import { expect, it } from 'vitest';
import { ModelStore } from '../../store/store.js';
import type { ModuxModel } from '../../model.js';
import { onDrawing, tours, useCaseWalk, walkthrough } from '../walkthrough.js';

const store = ModelStore.from({
  useCases: [{ id: 'pack', name: 'Pack' }, { id: 'undo', name: 'Unpack' }],
  roles: [{ id: 'clerk', name: 'Clerk' }],
  workflows: [{ id: 'ship', name: 'Shipping' }],
  pages: [{ id: 'form', name: 'Review' }],
});
const flow = { id: 'sale', name: 'Sale' };

it('reads dependencies in stable layers, retaining parallel steps and their prerequisites', () => {
  const { cards } = walkthrough({ ...flow, steps: [
    { id: 'c', name: 'Ship', dependsOnStepIds: ['a', 'b'], handoffWorkflowId: 'ship' },
    { id: 'a', name: 'Prepare', targetUseCaseId: 'pack', compensationUseCaseId: 'undo' },
    { id: 'b', name: 'Verify', roleId: 'clerk', formPageId: 'form' },
  ] }, store);
  expect(cards.map(c => c.step.id)).toEqual(['a', 'b', 'c']);
  expect(cards.map(c => c.links.map(l => l.label))).toEqual([['Pack', 'Unpack'], ['Clerk', 'Review'], ['Shipping']]);
  expect(cards[2].text.join(' ')).toContain('Prepare, Verify');
  expect(cards.flatMap(c => c.gaps)).toEqual([]);
});

it('keeps cyclic steps readable and reports dangling references without treating gateways as actions', () => {
  const { cards } = walkthrough({ ...flow, steps: [
    { id: 'a', name: 'Split', type: 'FORK' },
    { id: 'b', name: 'Route', dependsOnStepIds: ['missing'], targetUseCaseId: 'absent' },
    { id: 'c', name: 'Join', type: 'JOIN', dependsOnStepIds: ['d'] },
    { id: 'd', name: 'Stop', type: 'END', dependsOnStepIds: ['c'] },
  ] }, store);
  expect(cards[0].gaps).toEqual([]);
  expect(cards[1].gaps).toEqual([expect.stringContaining('missing'), expect.stringContaining('absent')]);
  expect(cards[1].links).toEqual([]);
  for (const card of cards.slice(2)) expect(card.gaps).toEqual([expect.stringContaining('cycle')]);
});

it('reads legacy process actions in order and distinguishes missing roles from missing use cases', () => {
  const { cards } = walkthrough({ ...flow, steps: [
    { id: 'a', name: 'Prepare', type: 'AUTOMATED', useCaseId: 'pack' },
    { id: 'b', name: 'Approve', type: 'HUMAN' },
    { id: 'c', name: 'Finish', type: 'AUTOMATED' },
  ] }, store);
  expect(cards[0].links).toEqual([{ id: 'pack', label: 'Pack' }]);
  expect(cards[1].gaps).toEqual([expect.stringContaining('role')]);
  expect(cards[2].gaps).toEqual([expect.stringContaining('use case')]);
  expect(walkthrough({ ...flow, steps: [] }, store).cards).toEqual([]);
});

it('reads what only a deadline leads to after the step that had it, and says so', () => {
  const read = (steps: Parameters<typeof walkthrough>[0]['steps']) => walkthrough({ ...flow, steps } as Parameters<typeof walkthrough>[0], store).cards;
  const cards = read([{ id: 'late', name: 'Expired', targetUseCaseId: 'undo' }, { id: 'ask', name: 'Review', roleId: 'clerk', timeoutStepId: 'late' }]);
  expect(cards.map(c => c.step.id)).toEqual(['ask', 'late']);
  expect(cards[1].text.join(' ')).toContain('Only when the time for Review runs out');
  // back to where it began is no cycle of dependencies
  const back = read([{ id: 'a', name: 'A', targetUseCaseId: 'pack' }, { id: 'b', name: 'B', roleId: 'clerk', dependsOnStepIds: ['a'], timeoutStepId: 'a' }]);
  expect(back.map(c => c.step.id)).toEqual(['a', 'b']);
  expect(back.flatMap(c => c.gaps)).toEqual([]);
});

it('tells the steps of a use case with what each one touches', () => {
  const named = new Map([['order', { label: 'Order' }], ['confirm', { label: 'confirm' }]]);
  const { cards } = useCaseWalk({ id: 'pay', name: 'Pay', steps: [
    { id: '1', type: 'CallAggregateOperation', aggregateId: 'order', operationId: 'confirm' },
    { id: '2', type: 'Custom', name: 'Tell', intent: 'Tell the customer', aggregateId: 'gone' },
  ] }, named);
  expect(cards.map(c => c.text)).toEqual([['Calls an operation: Order · confirm.'], ['Tell the customer']]);
  expect(cards[0].shows).toEqual(['1', 'order', 'confirm']);
});

it('looks at what holds a thing when the thing itself is not drawn', () => {
  const ownerOf = new Map<string, string | undefined>([['confirm', 'order'], ['order', 'sales'], ['x', 'y'], ['y', 'x']]);
  expect(onDrawing(['confirm', 'order', 'x', 'nobody'], new Set(['sales']), ownerOf)).toEqual(['sales']);
  expect(onDrawing(['confirm'], new Set(['order', 'sales']), ownerOf)).toEqual(['order']);
});

it('offers on a drawing the walks that go through it, from what starts them to what they end with', () => {
  const step = (id: string, useCaseId?: string) => ({ id, name: id.toUpperCase(), type: 'CallUseCase', useCaseId });
  const m = { boundedContexts: [{ id: 'sales', name: 'Sales', useCases: [{ id: 'pay', name: 'Pay', steps: [step('s1', 'pack'), step('s2')] }, { id: 'pack', name: 'Pack', steps: [step('s3')] }] }],
    workflows: [{ id: 'sale', name: 'Sale', triggerEvent: 'Paid', onCompletionEventName: 'Sent', steps: [{ id: 'w1', name: 'Send', targetUseCaseId: 'pack' }] }] } as unknown as ModuxModel;
  const events = ModelStore.from({ useCases: [{ id: 'pack', name: 'Pack' }], domainEvents: [{ id: 'paid', name: 'Paid' }], workflows: [{ id: 'sale', name: 'Sale', steps: [{ id: 'w1', description: 'By courier' }] }] });
  const offered = (...drawn: string[]) => tours(m, events, new Set(drawn));
  expect(offered('sale', 'pay', 'pack', 'paid')).toEqual([
    { id: 'sale', name: 'Sale', stops: [
      { name: 'Paid', text: ['Starts when Paid occurs.'], shows: ['sale', 'paid'] },
      { name: 'Send', text: ['By courier', 'Run the Pack use case.'], shows: ['sale', 'pack'] },
      { name: 'Sent', text: ['On completion, the flow publishes Sent.'], shows: ['sale'] },
    ] },
    { id: 'pay', name: 'Pay', stops: [{ name: 'S1', text: ['Runs another use case: Pack.'], shows: ['pay', 'pack'] }, { name: 'S2', text: ['Runs another use case.'], shows: ['pay'] }] },
  ]);
  expect(offered('paid', 'pack').map(x => x.id)).toEqual(['sale']); // the workflow itself is not there
  expect(offered('pack')).toEqual([]);
});
