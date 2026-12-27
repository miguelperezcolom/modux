import { expect, it } from 'vitest';
import { ModelStore } from '../../store/store.js';
import { compareTrace, eventCoverage, traceBytes } from '../workflow-trace.js';

const flow = {
  id: 'checkout', name: 'Checkout', triggerEvent: 'Requested', onCompletionEventName: 'Confirmed',
  steps: [
    { id: 'hold', name: 'Hold', completionEventName: 'Held', compensationUseCaseId: 'release' },
    { id: 'check', name: 'Check' },
    { id: 'approve', name: 'Approve', dependsOnStepIds: ['hold', 'check'], emittedEventName: 'Sent' },
  ],
};
const held = { stepId: 'hold', status: 'COMPLETED', eventName: 'Held' };
const checked = { stepId: 'check', status: 'COMPLETED' };
const approved = { stepId: 'approve', status: 'COMPLETED' };
const trace = (events: unknown[]) => ({ synthetic: true, workflowId: 'checkout', events });
function compare(...events: unknown[]) {
  const result = compareTrace(flow, JSON.stringify(trace(events)));
  if (typeof result === 'string') throw Error(result);
  return result;
}

it('accepts a twelve-step trace and reports the row of a replayed completion', () => {
  const steps = Array.from({ length: 12 }, (_, i) => ({
    id: String(i), name: 'Step ' + i, completionEventName: 'Done' + i,
    dependsOnStepIds: i ? [String(i - 1)] : [],
  }));
  const events = steps.map(s => ({ stepId: s.id, status: 'COMPLETED', eventName: s.completionEventName }));
  expect(compareTrace({ ...flow, steps }, JSON.stringify(trace([...events, events[11]])))).toEqual({
    issues: [{ row: 13, step: '11', issue: 'duplicate' }],
    states: new Map(steps.map(s => [s.id, 'COMPLETED'])),
  });
});

it('allows parallel order, waiting, rejection and modeled compensation', () => {
  const waiting = { stepId: 'approve', status: 'WAITING' };
  const rejected = { stepId: 'approve', status: 'REJECTED' };
  expect(compare(checked, held, waiting).states.get('approve')).toBe('WAITING');
  expect(compare(checked, held, waiting, approved).issues).toEqual([]);
  const result = compare(checked, held, waiting, rejected, { stepId: 'hold', status: 'COMPENSATED' });
  expect(result.issues).toEqual([]);
  expect(result.states.get('hold')).toBe('COMPENSATED');
  expect(result.states.get('approve')).toBe('REJECTED');
  expect(compare(checked, held, rejected, approved).issues[0].issue).toBe('transition');
});

it('keeps unmet dependencies blocked and allows a corrected observation', () => {
  const result = compare(checked, { ...held, eventName: 'Sent' }, approved,
    { stepId: 'hold', status: 'COMPLETED' }, held, approved, { ...checked, status: 'COMPENSATED' });
  expect(result.issues.map(i => i.issue)).toEqual(['mismatch', 'order', 'mismatch', 'compensation']);
  expect(result.states.get('approve')).toBe('COMPLETED');
  expect(compare({ stepId: 'hold', status: 'COMPENSATED' }).issues[0].issue).toBe('compensation');
});

it('rejects unknown fields and never reflects untrusted data into the report', () => {
  for (const invalid of [{ ...trace([]), synthetic: false }, { ...trace([]), payload: {} },
    trace([{ ...held, payload: {} }]), trace([null]), trace([{ ...held, status: 'OTHER' }]),
    trace(Array(2001).fill(held)), trace([{ ...held, status: 'WAITING' }])]) {
    expect(compareTrace(flow, JSON.stringify(invalid))).toEqual('format');
  }
  expect(compareTrace(flow, '{')).toEqual('format');
  expect(compareTrace(flow, ' '.repeat(traceBytes + 1))).toEqual('size');
  expect(compareTrace({ ...flow, id: 'other' }, JSON.stringify(trace([])))).toEqual('workflow');
  expect(compareTrace({ ...flow, steps: [...flow.steps, flow.steps[0]] }, JSON.stringify(trace([])))).toEqual('model');
  expect(compare({ ...held, stepId: 'private' }, { ...held, eventName: 'private' }).issues).toEqual([
    { row: 1, issue: 'unknown' }, { row: 2, step: 'hold', issue: 'mismatch' },
  ]);
});

it('distinguishes ambiguous names, external events and unhandled domain events', () => {
  const store = ModelStore.from({
    domainEvents: [{ id: 'hold', name: 'Held', schemaVersion: '1' }, { id: 'sent', name: 'Sent' },
      { id: 'done', name: 'Confirmed' }],
    integrationEvents: [{ id: 'other', name: 'Confirmed' }],
    projections: [{ id: 'calendar', handlers: [{ domainEventId: 'hold' }] }],
  });
  expect(eventCoverage(flow, store)).toEqual([
    { name: 'Requested', issue: 'external' },
    { name: 'Held', version: '1', unhandled: false },
    { name: 'Sent', version: undefined, unhandled: true },
    { name: 'Confirmed', issue: 'ambiguous' },
  ]);
});

it('accepts completed actions without an event when the modeled name is blank', () => {
  for (const completionEventName of ['', '  ']) {
    const step = { ...flow.steps[1], completionEventName };
    const result = compareTrace({ ...flow, steps: [step] }, JSON.stringify(trace([checked])));
    expect(result).toEqual({ issues: [], states: new Map([['check', 'COMPLETED']]) });
  }
});

it('reports numeric YAML versions and preserves string versions literally', () => {
  const store = ModelStore.from({ domainEvents: [
    { id: 'hold', name: 'Held', schemaVersion: 1 },
    { id: 'sent', name: 'Sent', schemaVersion: '1.0' },
    { id: 'done', name: 'Confirmed', schemaVersion: {} },
  ] });
  expect(eventCoverage(flow, store).map(item => item.version)).toEqual([undefined, '1', '1.0', undefined]);
});
