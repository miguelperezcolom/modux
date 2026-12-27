import type { WorkflowRef } from '../model.js';
import type { ModelStore } from '../store/store.js';

export const traceBytes = 256 * 1024;
type Status = 'COMPLETED' | 'WAITING' | 'REJECTED' | 'COMPENSATED';
type Issue = 'unknown' | 'duplicate' | 'order' | 'mismatch' | 'transition' | 'compensation';
const record = (value: unknown, fields: string[]): value is Record<string, unknown> =>
  !!value && typeof value === 'object' && !Array.isArray(value) &&
  Object.keys(value).every(key => fields.includes(key));
const identifier = (value: unknown): value is string =>
  typeof value === 'string' && value.length <= 256 && !!value.trim();

/** Compare one synthetic run. Never retain or interpolate arbitrary file contents in diagnostics. */
export function compareTrace(flow: WorkflowRef, text: string) {
  if (new TextEncoder().encode(text).length > traceBytes) return 'size';
  let input: unknown;
  try { input = JSON.parse(text); } catch { return 'format'; }
  if (!record(input, ['synthetic', 'workflowId', 'events']) || input.synthetic !== true ||
      !identifier(input.workflowId) || !Array.isArray(input.events) || input.events.length > 2000) return 'format';
  if (input.workflowId !== flow.id) return 'workflow';
  const steps = new Map(flow.steps.map(step => [step.id, step]));
  if (steps.size !== flow.steps.length || flow.steps.some(s => !identifier(s.id))) return 'model';
  const states = new Map<string, Status>();
  const issues: { row: number; issue: Issue; step?: string }[] = [];
  for (const [index, item] of input.events.entries()) {
    if (!record(item, ['stepId', 'status', 'eventName']) || !identifier(item.stepId) ||
        (item.status !== 'COMPLETED' && item.status !== 'WAITING' && item.status !== 'REJECTED' &&
         item.status !== 'COMPENSATED') ||
        ('eventName' in item && (!identifier(item.eventName) || item.status !== 'COMPLETED'))) return 'format';
    const step = steps.get(item.stepId);
    const warn = (issue: Issue) => issues.push({ row: index + 1, issue, step: step?.id });
    if (!step) { warn('unknown'); continue; }
    const previous = states.get(step.id);
    const expected = step.completionEventName?.trim() ? step.completionEventName : undefined;
    // Invalid observations never unlock downstream work.
    if (previous === item.status) warn('duplicate');
    else if (item.status === 'COMPENSATED') {
      if (previous !== 'COMPLETED' || !step.compensationUseCaseId) warn('compensation');
      else states.set(step.id, item.status);
    } else if (previous && previous !== 'WAITING') warn('transition');
    else if (step.dependsOnStepIds?.some(id => states.get(id) !== 'COMPLETED')) warn('order');
    else if (item.status === 'COMPLETED' && item.eventName !== expected) warn('mismatch');
    else states.set(step.id, item.status);
  }
  return { issues, states };
}

/** A local inventory, not evidence that an external event has no contract or consumers. */
export function eventCoverage(flow: WorkflowRef, store: ModelStore) {
  const names = new Set([flow.triggerEvent, ...flow.steps.flatMap(step =>
    [step.emittedEventName, step.completionEventName]), flow.onCompletionEventName].filter(identifier));
  const events = ['domainEvents', 'applicationEvents', 'integrationEvents'].flatMap(bucket =>
    store.all(bucket).map(event => ({ bucket, event })));
  const handled = new Set(store.all('projections').flatMap(p =>
    Array.isArray(p.handlers) ? p.handlers.map(h => h?.domainEventId) : []));
  return [...names].map(name => {
    const matches = events.filter(({ event }) => event.name === name);
    if (matches.length !== 1) return { name, issue: matches.length ? 'ambiguous' : 'external' } as const;
    const { bucket, event } = matches[0];
    // Unquoted YAML versions arrive as numbers. Do not stringify arbitrary objects.
    const raw = event.schemaVersion;
    const version = identifier(raw) || (typeof raw === 'number' && Number.isFinite(raw))
      ? String(raw) : undefined;
    return { name, version, unhandled: bucket === 'domainEvents' && !handled.has(event.id) };
  });
}
