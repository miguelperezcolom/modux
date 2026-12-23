/**
 * The body of an operation of an aggregate or of a domain service: its steps, one after another.
 * A step can hold others (an `If` what it does when it holds and when it does not, a `ForEach`
 * what it does with each one), so every command here looks for its step at any depth.
 */
import { t } from '../../i18n/index.js';
import { nested, type Element, type ModelStore } from '../store.js';
import { CommandError, type Handler } from '../spec.js';

export const OPERATION_OWNERS = ['aggregates', 'domainServices'];
/** Where a step keeps the ones inside it. */
export const BRANCHES = ['then', 'else', 'body'] as const;
type Branch = (typeof BRANCHES)[number];

/** The list with what `change` makes of the one that holds `id`; undefined when none does. */
function within(steps: Element[], id: string, change: (list: Element[], at: number) => Element[]): Element[] | undefined {
  const at = steps.findIndex((s) => s.id === id);
  if (at >= 0) return change(steps, at);
  for (const [i, step] of steps.entries()) for (const branch of BRANCHES) {
    const inner = within(nested(step[branch]), id, change);
    if (inner) return steps.map((s, j) => (j === i ? { ...s, [branch]: inner } : s));
  }
  return undefined;
}

/** Rewrites the list of steps that holds `id`, wherever it is. */
function rewrite(store: ModelStore, id: string, change: (list: Element[], at: number) => Element[]): boolean {
  for (const type of OPERATION_OWNERS) for (const owner of store.all(type)) for (const op of nested(owner.operations)) {
    const steps = within(nested(op.steps), id, change);
    if (!steps) continue;
    store.patch(type, owner.id, { operations: nested(owner.operations).map((o) => (o === op ? { ...o, steps } : o)) });
    return true;
  }
  return false;
}
const patchStep = (store: ModelStore, id: string, patch: (step: Element) => Record<string, unknown>) => {
  if (!rewrite(store, id, (list, at) => list.map((s, i) => (i === at ? { ...s, ...patch(s) } as Element : s))))
    throw new CommandError(t('store.unknown.step', { id }));
};
const all = (steps: Element[]): Element[] => steps.flatMap((s) => [s, ...BRANCHES.flatMap((b) => all(nested(s[b])))]);

/** Everything a step may point at: a step does one thing. */
const NOTHING = { aggregateId: undefined, operationId: undefined, domainEventId: undefined, modelMappingId: undefined, domainServiceId: undefined, as: undefined, fieldName: undefined, value: undefined };

export const OPERATION_STEP_COMMANDS: Record<string, Handler> = {
  /** One more step, at the end of an operation or inside a step that decides or repeats. */
  'add-operation-step': (store, command) => {
    const ownerId = String(command.ownerId), step = { id: String(command.id), name: command.name, type: 'Custom' } as Element;
    for (const type of OPERATION_OWNERS) {
      const owner = store.findOwner([type], 'operations', ownerId);
      if (!owner) continue;
      store.patch(type, owner.element.id, { operations: nested(owner.element.operations).map((o) => {
        const steps = nested(o.steps);
        return o.id !== ownerId || all(steps).some((s) => s.id === step.id) ? o : { ...o, steps: [...steps, step] };
      }) });
      return;
    }
    patchStep(store, ownerId, (holder) => {
      if (holder.type !== 'If' && holder.type !== 'ForEach') throw new CommandError(t('store.operationStep.cannotHold', { name: String(holder.name ?? holder.id) }));
      const branch: Branch = holder.type === 'ForEach' ? 'body' : command.branch === 'else' ? 'else' : 'then';
      const kept = nested(holder[branch]);
      if (kept.some((s) => s.id === step.id)) return {};
      return { [branch]: [...kept, step] };
    });
  },

  'remove-operation-step': (store, command) => {
    rewrite(store, String(command.id), (list, at) => list.filter((_, i) => i !== at));
  },

  /** What a step does, from what it points at. Null: nothing yet. */
  'set-operation-step-target': (store, command) => {
    const at = String(command.targetId ?? '');
    let does: Record<string, unknown> | undefined;
    let owner: { element: Element } | undefined;
    if (!at) does = { type: 'Custom' };
    else if (store.has('domainEvents', at)) does = { type: 'PublishDomainEvent', domainEventId: at };
    else if (store.has('modelMappings', at)) does = { type: 'ApplyModelMapping', modelMappingId: at };
    else if (store.has('aggregates', at)) does = { type: command.reads ? 'ReadAggregate' : 'SaveAggregate', aggregateId: at };
    else if (store.has('domainServices', at)) does = { type: 'CallDomainService', domainServiceId: at };
    else if ((owner = store.findOwner(['aggregates'], 'operations', at))) does = { type: 'CallAggregateOperation', aggregateId: owner.element.id, operationId: at };
    else if ((owner = store.findOwner(['domainServices'], 'operations', at))) does = { type: 'CallDomainService', domainServiceId: owner.element.id, operationId: at };
    else if ((owner = store.findOwner(['models'], 'fields', at))) does = { type: 'SetField', fieldName: nested(owner.element.fields).find((f) => f.id === at)!.name };
    if (!does) throw new CommandError(t('store.unknown.element', { id: at }));
    patchStep(store, String(command.id), () => ({ ...NOTHING, ...does }));
  },

  /** A step goes right after another one of the same list. */
  'order-operation-step': (store, command) => {
    rewrite(store, String(command.id), (list, at) => {
      const moved = list[at], rest = list.filter((_, i) => i !== at), after = rest.findIndex((s) => s.id === command.afterId);
      return after < 0 ? list : [...rest.slice(0, after + 1), moved, ...rest.slice(after + 1)];
    });
  },

  /** The kind of a step and its details. What it holds follows it between a decision and a loop. */
  'set-operation-step': (store, command) => {
    const { kind: _kind, id, type, ...details } = command as Record<string, unknown> & { kind: string; id: string; type?: string };
    patchStep(store, String(id), (step) => {
      const patch: Record<string, unknown> = Object.fromEntries(Object.entries(details).map(([k, v]) => [k, String(v ?? '').trim() || undefined]));
      if (type === undefined || type === step.type) return patch;
      const inside = BRANCHES.flatMap((b) => nested(step[b]));
      const holds = type === 'ForEach' ? 'body' : type === 'If' ? 'then' : undefined;
      if (inside.length && !holds) throw new CommandError(t('store.operationStep.holdsOthers', { name: String(step.name ?? step.id) }));
      return { ...NOTHING, condition: undefined, collection: undefined, itemVar: undefined, then: undefined, else: undefined, body: undefined,
        type, ...(holds && inside.length ? { [holds]: inside } : {}), ...patch };
    });
  },

  /** Which branch of its `If` a step is in. */
  'set-operation-step-branch': (store, command) => {
    const id = String(command.id), to = command.branch === 'else' ? 'else' : 'then', from = to === 'else' ? 'then' : 'else';
    const holder = OPERATION_OWNERS.flatMap((type) => store.all(type)).flatMap((o) => nested(o.operations)).flatMap((o) => all(nested(o.steps)))
      .find((s) => nested(s[from]).some((x) => x.id === id));
    if (!holder) return;
    patchStep(store, String(holder.id), (step) => ({
      [from]: nested(step[from]).filter((s) => s.id !== id), [to]: [...nested(step[to]), nested(step[from]).find((s) => s.id === id)!],
    }));
  },
};

/** Renames or describes a step of an operation, wherever it is. */
export function patchOperationStep(store: ModelStore, id: string, patch: Record<string, unknown>): void {
  rewrite(store, id, (list, at) => list.map((s, i) => (i === at ? { ...s, ...patch } as Element : s)));
}

/** What names a field by its name follows it: where a text search looks, and what a step of an operation sets. */
export function fieldRenamed(store: ModelStore, modelId: string, before: string, after: string): void {
  for (const q of store.all('queryServices')) {
    const operations = nested(q.operations);
    const looks = (o: Element) => o.outputModelId === modelId && nested(o.searchFields).some((x) => x.field === before);
    if (operations.some(looks)) store.patch('queryServices', q.id, { operations: operations.map((o) =>
      (looks(o) ? { ...o, searchFields: nested(o.searchFields).map((x) => (x.field === before ? { ...x, field: after } : x)) } : o)) });
  }
  for (const a of store.all('aggregates')) if (a.modelId === modelId)
    for (const s of nested(a.operations).flatMap((o) => all(nested(o.steps)))) if (s.fieldName === before) patchStep(store, s.id, () => ({ fieldName: after }));
}
