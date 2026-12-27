/**
 * What things DO: an aggregate's operations, the events they emit, and the steps a use case runs.
 *
 * Almost every command here is really «draw an arrow», and an arrow between two elements is
 * stored as a STEP on the caller. That is the asymmetry worth knowing: the callee never learns it
 * is being called, so removing a call only ever touches the caller's own file.
 *
 * Ported from `EditorApiController`.
 */

import { nested, type Element, type ModelStore } from '../store.js';
import { setUseCaseAccess } from '../use-case-access.js';
import { OPERATION_OWNERS } from './operation-steps.js';
import { CommandError, type Handler } from '../spec.js';
import { t, type MessageKey } from '../../i18n/index.js';

/** Step types that stand for «this use case reaches into that aggregate». */
const AGGREGATE_STEPS = ['CallAggregateOperation', 'SaveAggregate'];

export const BEHAVIOR_COMMANDS: Record<string, Handler> = {
  'add-operation': (store, command) => {
    // a domain service has them too
    const type = OPERATION_OWNERS.find((x) => store.has(x, String(command.aggregateId))) ?? 'aggregates';
    const owner = mustGet(store, type, command.aggregateId, 'store.kind.aggregate');
    const id = String(command.id);
    const operations = nested(owner.operations);
    if (operations.some((o) => o.id === id)) return;
    store.patch(type, owner.id, {
      operations: [...operations, { id, name: command.name, type: 'CUSTOM' }],
    });
  },

  /** What a custom operation does: the spec of its hook in the developer-owned module. */
  'set-operation-intent': (store, command) => {
    const id = String(command.id);
    const owner = store.findOwner(OPERATION_OWNERS, 'operations', id);
    if (!owner) throw new CommandError(t('store.unknown.operation', { id: id }));
    const text = String(command.intent ?? '').trim();
    store.patch(owner.type, owner.element.id, {
      operations: nested(owner.element.operations).map((o) => (o.id === id ? { ...o, intent: text || null } : o)),
    });
  },

  'remove-operation': (store, command) => {
    const id = String(command.id);
    const owner = store.findOwner(OPERATION_OWNERS, 'operations', id);
    if (!owner) return;
    store.patch(owner.type, owner.element.id, {
      operations: nested(owner.element.operations).filter((o) => o.id !== id),
    });
  },

  /**
   * Who emits what. Two different mechanisms behind one gesture: a use case emits an APPLICATION
   * event as a step in its pipeline, while an aggregate or domain service emits a DOMAIN event
   * from one of its operations. The target's type decides which.
   */
  'add-emission': (store, command) => {
    const targetId = String(command.targetId);
    if (store.has('applicationEvents', targetId)) {
      const event = store.get('applicationEvents', targetId)!;
      const useCase = store.get('useCases', String(command.sourceId));
      if (!useCase) {
        throw new CommandError(t('store.behavior.applicationEventEmitter', { id: command.sourceId }));
      }
      const steps = nested(useCase.steps);
      if (steps.some((step) => step.applicationEventId === targetId)) return;
      store.patch('useCases', useCase.id, {
        steps: [...steps, {
          id: `step-emit-${targetId}`,
          name: `publish${event.name ?? targetId}`,
          type: 'PublishApplicationEvent',
          applicationEventId: targetId,
        }],
      });
      return;
    }
    const event = store.get('domainEvents', targetId);
    if (!event) throw new CommandError(t('store.unknown.domainEvent', { id: targetId }));
    // A use case publishes a domain event as one of its steps (as the CRUD trio does): the
    // event carries what the use case decided, so it goes out after the steps before it.
    const publisher = store.get('useCases', String(command.sourceId));
    if (publisher) {
      const steps = nested(publisher.steps);
      if (steps.some((step) => step.type === 'PublishDomainEvent' && step.domainEventId === targetId)) return;
      store.patch('useCases', publisher.id, {
        steps: [...steps, {
          id: `step-publish-${targetId}`,
          name: `publish${event.name ?? targetId}`,
          type: 'PublishDomainEvent',
          domainEventId: targetId,
        }],
      });
      return;
    }
    const emitter = findEmitter(store, String(command.sourceId));
    const operations = withEmissionAdded(nested(emitter.element.operations), event);
    if (operations) store.patch(emitter.type, emitter.element.id, { operations });
  },

  'remove-emission': (store, command) => {
    const targetId = String(command.targetId);
    if (store.has('applicationEvents', targetId)) {
      const useCase = store.get('useCases', String(command.sourceId));
      if (!useCase) return;
      store.patch('useCases', useCase.id, {
        steps: nested(useCase.steps).filter((step) => step.applicationEventId !== targetId),
      });
      return;
    }
    const event = store.get('domainEvents', targetId);
    if (!event) throw new CommandError(t('store.unknown.domainEvent', { id: targetId }));
    const publisher = store.get('useCases', String(command.sourceId));
    if (publisher) {
      store.patch('useCases', publisher.id, {
        steps: nested(publisher.steps).filter((step) => !(step.type === 'PublishDomainEvent' && step.domainEventId === targetId)),
      });
      return;
    }
    for (const type of ['aggregates', 'domainServices']) {
      const emitter = store.get(type, String(command.sourceId));
      if (!emitter) continue;
      store.patch(type, emitter.id, {
        operations: withEmissionRemoved(nested(emitter.operations), event),
      });
    }
  },

  /** A use case reaches into an aggregate. Wired to its only operation when there is just one. */
  'add-aggregate-call': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.sourceId, 'store.kind.useCase');
    const aggregate = mustGet(store, 'aggregates', command.targetId, 'store.kind.aggregate');
    const steps = nested(useCase.steps);
    const already = steps.some((step) =>
      AGGREGATE_STEPS.includes(String(step.type)) && step.aggregateId === aggregate.id);
    if (already) return;
    const operations = nested(aggregate.operations);
    store.patch('useCases', useCase.id, {
      steps: [...steps, {
        id: `step-call-${aggregate.id}`,
        name: `call${capitalize(String(aggregate.name ?? aggregate.id))}`,
        type: 'CallAggregateOperation',
        aggregateId: aggregate.id,
        // an unambiguous choice is made for you; anything else is left to be chosen
        operationId: operations.length === 1 ? operations[0].id : null,
      }],
    });
  },

  'remove-aggregate-call': (store, command) => {
    const useCase = store.get('useCases', String(command.sourceId));
    if (!useCase) return;
    store.patch('useCases', useCase.id, {
      steps: nested(useCase.steps).filter((step) => !(
        AGGREGATE_STEPS.includes(String(step.type)) && step.aggregateId === command.targetId)),
    });
  },

  'add-use-case-call': (store, command) => {
    const source = mustGet(store, 'useCases', command.sourceId, 'store.kind.useCase');
    const target = mustGet(store, 'useCases', command.targetId, 'store.kind.useCase');
    if (source.id === target.id) {
      throw new CommandError(t('store.behavior.useCaseCallsSelf'));
    }
    const steps = nested(source.steps);
    if (steps.some((step) => step.type === 'CallUseCase' && step.useCaseId === target.id)) return;
    // a call brings what the decision needs: before the first custom step (or the first
    // publication), so its answer is at hand for the logic — mirrors EditorApiController
    const call = {
      id: `step-call-${target.id}`,
      name: `call${capitalize(String(target.name ?? target.id))}`,
      type: 'CallUseCase',
      useCaseId: target.id,
    };
    const firstOf = (type: string) => steps.findIndex((step) => step.type === type);
    const at = [firstOf('Custom'), firstOf('PublishDomainEvent')].find((i) => i >= 0) ?? steps.length;
    store.patch('useCases', source.id, { steps: [...steps.slice(0, at), call, ...steps.slice(at)] });
  },

  'remove-use-case-call': (store, command) => {
    const source = store.get('useCases', String(command.sourceId));
    if (!source) return;
    store.patch('useCases', source.id, {
      steps: nested(source.steps).filter((step) =>
        !(step.type === 'CallUseCase' && step.useCaseId === command.targetId)),
    });
  },

  'add-query-call': (store, command) => {
    const source = mustGet(store, 'useCases', command.sourceId, 'store.kind.useCase');
    const target = mustGet(store, 'queryServices', command.targetId, 'store.kind.queryService');
    const steps = nested(source.steps);
    if (steps.some((step) => step.queryServiceId === target.id)) return;
    store.patch('useCases', source.id, {
      steps: [...steps, {
        id: `step-query-${target.id}`,
        name: `query${capitalize(String(target.name ?? target.id))}`,
        type: 'CallQueryService',
        queryServiceId: target.id,
      }],
    });
  },

  'remove-query-call': (store, command) => {
    const source = store.get('useCases', String(command.sourceId));
    if (!source) return;
    store.patch('useCases', source.id, {
      steps: nested(source.steps).filter((step) => step.queryServiceId !== command.targetId),
    });
  },

  'add-use-case-step': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.useCaseId, 'store.kind.useCase');
    const id = String(command.id);
    const steps = nested(useCase.steps);
    if (steps.some((step) => step.id === id)) return;
    // before any trailing publish: an event goes out with what the steps before it decided
    let at = steps.length;
    while (at > 0 && String(steps[at - 1].type).startsWith('Publish')) at--;
    const step = { id, name: command.name, type: 'Custom', ...(command.intent ? { intent: command.intent } : {}) };
    store.patch('useCases', useCase.id, { steps: [...steps.slice(0, at), step, ...steps.slice(at)] });
  },

  'add-mapping-step': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.useCaseId, 'store.kind.useCase');
    const mapping = mustGet(store, 'modelMappings', command.mappingId, 'store.kind.mapping');
    const steps = nested(useCase.steps);
    if (steps.some((step) => step.modelMappingId === mapping.id)) return;
    let at = steps.length;
    while (at > 0 && String(steps[at - 1].type).startsWith('Publish')) at--;
    const step = { id: String(command.id), name: mapping.name ?? mapping.id, type: 'ApplyModelMapping', modelMappingId: mapping.id };
    store.patch('useCases', useCase.id, { steps: [...steps.slice(0, at), step, ...steps.slice(at)] });
  },

  /** What a custom step has to do: the spec of its hook in the developer-owned module. */
  'set-use-case-step-intent': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.useCaseId, 'store.kind.useCase');
    const text = String(command.intent ?? '').trim();
    store.patch('useCases', useCase.id, {
      steps: nested(useCase.steps).map((step) =>
        (step.id === command.stepId ? { ...step, intent: text || null } : step)),
    });
  },

  /** What a use case must do in one concrete case. Creates it, or changes what is given. */
  'set-use-case-scenario': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.useCaseId, 'store.kind.useCase');
    const scenarios = nested(useCase.scenarios);
    const id = String(command.id);
    const patch: Record<string, unknown> = {};
    if ('name' in command) patch.name = String(command.name ?? '').trim() || null;
    if ('text' in command) patch.text = String(command.text ?? '').trim() || null;
    // what is left empty is not written
    for (const part of ['given', 'when', 'then', 'result', 'requirementIds'] as const)
      if (part in command) patch[part] = Object.keys((command[part] as object | undefined) ?? {}).length ? command[part] : null;
    store.patch('useCases', useCase.id, {
      scenarios: scenarios.some((s) => s.id === id) ? scenarios.map((s) => (s.id === id ? { ...s, ...patch } : s)) : [...scenarios, { id, ...patch }],
    });
  },

  'remove-use-case-scenario': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.useCaseId, 'store.kind.useCase');
    store.patch('useCases', useCase.id, { scenarios: nested(useCase.scenarios).filter((s) => s.id !== command.id) });
  },

  /** Order is meaningful within a use case: move a step up (-1) or down (+1). */
  'move-use-case-step': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.useCaseId, 'store.kind.useCase');
    const steps = [...nested(useCase.steps)];
    const from = steps.findIndex((step) => step.id === command.stepId);
    const to = from + Number(command.delta ?? 0);
    if (from < 0 || to < 0 || to >= steps.length) return;
    const [step] = steps.splice(from, 1);
    steps.splice(to, 0, step);
    store.patch('useCases', useCase.id, { steps });
  },

  /**
   * What a step does, from what it points at: a use case is called, an aggregate saved (or read), an
   * operation of it called, a gateway called, an event published, a mapping applied. Null: nothing yet.
   */
  'set-use-case-step-target': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.useCaseId, 'store.kind.useCase');
    const at = String(command.targetId ?? '');
    const inside = (type: string, list = 'operations') => store.all(type).find((e) => nested(e[list]).some((o) => o.id === at))?.id;
    let does: Record<string, unknown> | undefined;
    let owner: string | undefined;
    if (!at) does = { type: 'Custom' };
    else if (store.has('useCases', at)) does = { type: 'CallUseCase', useCaseId: at };
    else if (store.has('aggregates', at)) does = { type: command.reads ? 'ReadAggregate' : 'SaveAggregate', aggregateId: at };
    else if (store.has('domainEvents', at)) does = { type: 'PublishDomainEvent', domainEventId: at };
    else if (store.has('applicationEvents', at)) does = { type: 'PublishApplicationEvent', applicationEventId: at };
    else if (store.has('modelMappings', at)) does = { type: 'ApplyModelMapping', modelMappingId: at };
    else if ((owner = inside('aggregates'))) does = { type: 'CallAggregateOperation', aggregateId: owner, operationId: at };
    else if (store.has('domainServices', at)) does = { type: 'CallDomainService', domainServiceId: at };
    else if ((owner = inside('domainServices'))) does = { type: 'CallDomainService', domainServiceId: owner, operationId: at };
    else if ((owner = inside('gateways'))) does = { type: 'CallGateway', gatewayId: owner, gatewayOperationId: at };
    else if ((owner = inside('queryServices'))) does = { type: 'CallQueryService', queryServiceId: owner, queryOperationId: at };
    if (!does) throw new CommandError(t('store.unknown.element', { id: at }));
    store.patch('useCases', useCase.id, {
      steps: nested(useCase.steps).map((step) => {
        if (step.id !== command.id) return step;
        const { useCaseId, aggregateId, operationId, domainEventId, applicationEventId, modelMappingId, gatewayId, gatewayOperationId, queryServiceId, queryOperationId, domainServiceId, as, ...rest } = step;
        return { ...rest, ...does };
      }),
    });
  },

  /** A step goes right after another one. */
  'order-use-case-step': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.useCaseId, 'store.kind.useCase');
    const steps = nested(useCase.steps), moved = steps.find((s) => s.id === command.id);
    const rest = steps.filter((s) => s !== moved), after = rest.findIndex((s) => s.id === command.afterId);
    if (moved && after >= 0) store.patch('useCases', useCase.id, { steps: [...rest.slice(0, after + 1), moved, ...rest.slice(after + 1)] });
  },

  'set-use-case-access': setUseCaseAccess,

  /** The use case's contract: what it takes, what it returns, whether it answers over REST. */
  'set-use-case-contract': (store, command) => {
    const useCase = mustGet(store, 'useCases', command.id, 'store.kind.useCase');
    const patch: Record<string, unknown> = {};
    for (const key of ['inputModelId', 'outputModelId'] as const) {
      if (!(key in command)) continue;
      const modelId = command[key] ? String(command[key]) : null;
      if (modelId && !store.has('models', modelId)) throw new CommandError(t('store.unknown.model', { id: modelId }));
      patch[key] = modelId;
    }
    for (const key of ['exposedAsRest', 'exposedAsUi'] as const) if (key in command) patch[key] = command[key] === true;
    if ('aiOperationType' in command) {
      const kind = command.aiOperationType;
      if (kind !== null && kind !== 'QUERY' && kind !== 'COMMAND') {
        throw new CommandError(t('store.error.valueNotValid', { field: 'aiOperationType' }));
      }
      patch.aiOperationType = kind;
    }
    const roleId = 'approvalRoleId' in command ? command.approvalRoleId : useCase.approvalRoleId;
    const intent = 'aiOperationType' in command ? command.aiOperationType : useCase.aiOperationType;
    if (roleId != null) {
      const role = typeof roleId === 'string' && roleId ? store.get('roles', roleId) : undefined;
      if (intent !== 'COMMAND' || !role || role.anonymous || (role.projectId && useCase.projectId && role.projectId !== useCase.projectId)) {
        throw new CommandError(t('store.error.valueNotValid', { field: 'approvalRoleId' }));
      }
    }
    if ('approvalRoleId' in command) patch.approvalRoleId = roleId;
    store.patch('useCases', useCase.id, patch);
  },

  'remove-use-case-step': (store, command) => {
    const useCase = store.get('useCases', String(command.useCaseId));
    if (!useCase) return;
    store.patch('useCases', useCase.id, {
      steps: nested(useCase.steps).filter((step) => step.id !== command.id),
    });
  },
};

/**
 * Add a domain event to what an emitter's operations announce.
 *
 * `emits` is a comma-separated list of event NAMES, not ids — that is the stored shape, and
 * matching case-insensitively on the name is how a duplicate is spotted. An emitter with no
 * operation yet gets a stub, so the arrow can be drawn before the operation is thought of.
 * Returns null when there is nothing to change.
 */
function withEmissionAdded(operations: Element[], event: Element): Element[] | null {
  const eventName = String(event.name ?? '').trim();
  const already = operations.some((op) => emitsOf(op)
    .some((name) => name.toLowerCase() === eventName.toLowerCase()));
  if (already) return null;
  if (!operations.length) {
    return [{
      id: `op-emit-${event.id}`,
      name: `emit${eventName}`,
      emits: eventName,
      type: 'CUSTOM',
    }];
  }
  const [first, ...rest] = operations;
  const emits = first.emits && String(first.emits).trim()
    ? `${first.emits},${eventName}` : eventName;
  return [{ ...first, emits }, ...rest];
}

function withEmissionRemoved(operations: Element[], event: Element): Element[] {
  const eventName = String(event.name ?? '').trim().toLowerCase();
  return operations
    .map((op) => ({
      ...op,
      emits: emitsOf(op).filter((name) => name.toLowerCase() !== eventName).join(','),
    }))
    // a stub minted just to carry this emission leaves with it
    .filter((op) => !(String(op.id).startsWith('op-emit-') && !op.emits));
}

const emitsOf = (operation: Element) =>
  String(operation.emits ?? '').split(',').map((name) => name.trim()).filter(Boolean);

/** An aggregate or a domain service — the two things that emit domain events. */
function findEmitter(store: ModelStore, id: string): { type: string; element: Element } {
  for (const type of ['aggregates', 'domainServices']) {
    const element = store.get(type, id);
    if (element) return { type, element };
  }
  throw new CommandError(t('store.behavior.domainEventEmitter', { id }));
}

function mustGet(store: ModelStore, type: string, id: unknown, label: MessageKey): Element {
  const element = store.get(type, String(id));
  if (!element) throw new CommandError(t('store.error.unknownKind', { kind: t(label), id: String(id) }));
  return element;
}

const capitalize = (value: string) =>
  value ? value.charAt(0).toUpperCase() + value.slice(1) : value;

/** Element shapes this block creates, for the schema-defaults check in tests. */
export const BEHAVIOR_TYPES: string[] = [];
