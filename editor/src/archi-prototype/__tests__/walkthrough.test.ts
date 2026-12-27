import { expect, it } from 'vitest';
import { ModelStore } from '../../store/store.js';
import { walkthrough } from '../walkthrough.js';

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
