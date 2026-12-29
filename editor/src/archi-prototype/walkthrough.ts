import { t, type MessageKey } from '../i18n/index.js';
import type { ModuxModel, ProcessRef, UseCaseRef, WorkflowRef, WorkflowStepRef } from '../model.js';
import type { ModelStore } from '../store/store.js';
import { catalogEntries, type CatalogEntry } from './catalog.js';

type Step = WorkflowStepRef & { useCaseId?: string };

/** A reading order only. Independent steps share a layer, retaining their declaration order. */
function ordered(steps: Step[]) {
  const remaining = new Set(steps);
  const known = new Set(steps.map(s => s.id));
  const read = new Set<string>();
  /** Where only a deadline that ran out leads: read after the step that had it. */
  const inTime = (s: Step) => steps.every(o => o.timeoutStepId !== s.id || o === s || read.has(o.id));
  const result: Step[] = [];
  while (remaining.size) {
    const free = [...remaining].filter(s => s.dependsOnStepIds?.every(id => !known.has(id) || read.has(id)) ?? true);
    if (!free.length) break; // cycles and their dependents are still readable
    const ready = free.filter(inTime);
    for (const step of ready.length ? ready : free) {
      remaining.delete(step);
      read.add(step.id);
      result.push(step);
    }
  }
  return { steps: [...result, ...remaining], blocked: remaining };
}

/** One step told: what happens, what it names, what is missing, and what to look at on a drawing. */
export interface WalkCard {
  step: { id: string; name?: string; type?: string };
  text: string[];
  links: { id: string; label: string }[];
  gaps: string[];
  shows: string[];
}
export interface Walk {
  flow: { id: string; name: string; triggerEvent?: string; onCompletionEventName?: string };
  /** What starts it, to look at. */
  from: string[];
  to: string[];
  cards: WalkCard[];
}

/** An event is named, not referred to: only one with that name is that one. */
function eventNamed(store: ModelStore, name: string | undefined): string[] {
  const found = name ? ['domainEvents', 'applicationEvents', 'integrationEvents'].flatMap(type => store.all(type)).filter(e => e.name === name) : [];
  return found.length === 1 ? [found[0].id] : [];
}

export function walkthrough(flow: ProcessRef | WorkflowRef, store: ModelStore): Walk {
  const { steps, blocked } = ordered(flow.steps);
  const names = new Map(steps.map(s => [s.id, s.name || s.id]));
  const written = ['workflows', 'processes'].flatMap(type => (store.get(type, flow.id)?.steps ?? []) as { id?: string; description?: string }[]);
  const cards = steps.map((step): WalkCard => {
    const links: { id: string; label: string }[] = [];
    const text: string[] = [];
    const gaps: string[] = [];
    function mention(bucket: string, id: string | undefined, key: MessageKey) {
      if (!id) return;
      const item = store.get(bucket, id);
      if (!item) {
        gaps.push(t('archi.walk.broken', { id }));
        return;
      }
      const label = String(item.name || id);
      text.push(t(key, { name: label }));
      if (!links.some(link => link.id === id)) links.push({ id, label });
    }
    const said = written.find(s => s.id === step.id)?.description?.trim();
    if (said) text.push(said);
    for (const other of steps) if (other.timeoutStepId === step.id && other !== step) text.push(t('archi.walk.late', { name: names.get(other.id)! }));
    const dependencies = step.dependsOnStepIds ?? [];
    for (const id of dependencies) if (!names.has(id)) gaps.push(t('archi.walk.missingStep', { id }));
    if (blocked.has(step)) gaps.push(t('archi.walk.cycle'));
    if (dependencies.length) text.push(t('archi.walk.after', { names: dependencies.map(id => names.get(id) ?? id).join(', ') }));
    if (step.emittedEventName) text.push(t('archi.walk.emit', { name: step.emittedEventName }));
    const human = step.roleId || step.type === 'USER_TASK' || step.type === 'HUMAN';
    const target = step.targetUseCaseId || step.useCaseId;
    if (human && !step.roleId) gaps.push(t('archi.walk.needRole'));
    if (!human && !target && !step.handoffWorkflowId && !step.agentId &&
        ['AUTOMATED', 'ACTION', 'TASK', ''].includes(step.type ?? '')) {
      gaps.push(t('archi.walk.needAction'));
    }
    mention('roles', step.roleId, 'archi.walk.role');
    mention('pages', step.formPageId, 'archi.walk.form');
    mention('aiAgents', step.agentId, 'archi.walk.agent');
    mention('useCases', target, 'archi.walk.action');
    mention('workflows', step.handoffWorkflowId, 'archi.walk.handoff');
    if (step.deadline) text.push(t('archi.walk.due', { duration: step.deadline }));
    if (step.completionEventName) text.push(t('archi.walk.wait', { name: step.completionEventName }));
    mention('useCases', step.compensationUseCaseId, 'archi.walk.undo');
    return { step, text, links, gaps, shows: [step.id, ...links.map(l => l.id), ...eventNamed(store, step.emittedEventName), ...eventNamed(store, step.completionEventName)] };
  });
  const starts = [flow.triggerAggregateId, ...('triggerUseCaseId' in flow || 'triggerDomainServiceId' in flow ? [flow.triggerUseCaseId, flow.triggerDomainServiceId] : [])];
  return { flow, cards, from: [...starts.filter(id => !!id) as string[], ...eventNamed(store, flow.triggerEvent)], to: eventNamed(store, flow.onCompletionEventName) };
}

type Named = ReadonlyMap<string, Pick<CatalogEntry, 'label'>>;

/** The steps of a use case, in the order they run. */
export function useCaseWalk(uc: UseCaseRef, named: Named): Walk {
  const cards = (uc.steps ?? []).map((step): WalkCard => {
    const ids = [step.aggregateId, step.domainServiceId, step.queryServiceId, step.operationId, step.queryOperationId, step.useCaseId,
      step.externalUseCaseId, step.gatewayOperationId, step.domainEventId, step.applicationEventId, step.modelMappingId].filter(id => !!id) as string[];
    const links = ids.flatMap(id => (named.has(id) ? [{ id, label: named.get(id)!.label }] : []));
    const key = `archi.stepKind.${step.type}` as MessageKey, does = step.type && step.type !== 'Custom' && t(key) !== key ? t(key) : '';
    const text = [does && links.length ? `${does}: ${links.map(l => l.label).join(' · ')}.` : does && `${does}.`, step.intent?.trim() ?? ''].filter(s => s);
    return { step, text, links, gaps: [], shows: [step.id, ...ids] };
  });
  return { flow: uc, cards, from: [], to: [] };
}

/** What is drawn of those: each one, or else what holds it (the aggregate of an operation, the context of a use case). */
export function onDrawing(ids: readonly string[], drawn: ReadonlySet<string>, ownerOf: ReadonlyMap<string, string | undefined>): string[] {
  const found = new Set<string>();
  for (const id of ids) {
    const seen = new Set<string>();
    let at: string | undefined = id;
    while (at && !drawn.has(at) && !seen.has(at)) { seen.add(at); at = ownerOf.get(at); }
    if (at && drawn.has(at)) found.add(at);
  }
  return [...found];
}

/** A walk over a drawing: at each stop, what is told and which of the boxes there have to do with it. */
export interface Tour { id: string; name: string; stops: { name: string; text: string[]; shows: string[] }[] }

/**
 * The walks that say something about that drawing: the use cases in it, and the workflows and processes in it or
 * going through two of its elements. One of a single stop is no walk.
 */
export function tours(m: ModuxModel, store: ModelStore, drawn: ReadonlySet<string>): Tour[] {
  const named = new Map(catalogEntries(m).map(e => [e.id, e])), ownerOf = new Map([...named].map(([id, e]) => [id, e.ownerId]));
  const flows = [...(m.workflows ?? []), ...(m.processes ?? [])].map(f => walkthrough(f, store))
    .filter(w => drawn.has(w.flow.id) || new Set([...w.from, ...w.to, ...w.cards.flatMap(c => c.shows)].filter(id => drawn.has(id))).size > 1);
  const useCases = [...m.boundedContexts.flatMap(c => c.useCases ?? []), ...(m.looseUseCases ?? [])].filter(u => drawn.has(u.id)).map(u => useCaseWalk(u, named));
  return [...flows, ...useCases].map(({ flow, cards, from, to }) => {
    const stop = (name: string, text: string[], ids: string[]) => ({ name, text, shows: onDrawing([flow.id, ...ids], drawn, ownerOf) });
    return { id: flow.id, name: flow.name, stops: [
      ...(flow.triggerEvent ? [stop(flow.triggerEvent, [t('archi.walk.start', { name: flow.triggerEvent })], from)] : []),
      ...cards.map(c => stop(c.step.name || c.step.id, c.text, c.shows)),
      ...(flow.onCompletionEventName ? [stop(flow.onCompletionEventName, [t('archi.walk.finish', { name: flow.onCompletionEventName })], to)] : []),
    ] };
  }).filter(tour => tour.stops.length > 1);
}
