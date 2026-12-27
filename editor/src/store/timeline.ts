/**
 * The system as Event Modeling tells it: what happens, one slice after another. Who or what starts it, what is
 * asked for or looked at, and the events it leaves or hears. All of it is worked out from the model: there is
 * nothing here to draw or to keep up to date.
 */
import { reaching } from './matrix.js';
import { namedIn } from './named.js';
import { crudUseCaseIds } from './scaffold.js';
import type { ModelStore } from './store.js';

type Node = Record<string, unknown>;
type Element = Node & { id: string };

/** Without an id it is only a name: nothing in the model declares it. */
export interface Sticky { id?: string; name: string; type: string; fields: string[]; contextId?: string }
export interface Starter extends Sticky { /** The events that wake it up. */ when: string[] }
export interface Slice {
  id: string;
  /** Something is asked for, something is looked at, or something is done on its own. */
  kind: 'command' | 'read' | 'automation';
  contextId?: string;
  what: Sticky;
  /** Who asks for it; of what is looked at, who looks. */
  starters: Starter[];
  /** What it leaves; of what is looked at, what fills it. */
  leaves: Sticky[]; hears: Sticky[];
  /** What it reads that is not an event: an aggregate, a table of somebody else. */
  from: Sticky[];
  /** Every element told here: what is found about any of them belongs to this slice. */
  elements: string[];
}

const EVENTS = ['domainEvents', 'applicationEvents', 'integrationEvents'];
/** What acts when something happens: the fields that say when, and the ones that say what it announces. */
const ON_ITS_OWN: Record<string, { when: string[]; announces?: string[] }> = {
  subscriptions: { when: ['eventName'] }, flows: { when: ['triggerEvent'] }, sagas: { when: ['triggeringEventIds'] },
  workflows: { when: ['triggerEvent'], announces: ['onCompletionEventName'] }, processes: { when: ['triggerEvent'], announces: ['onCompletionEventName'] },
  aiAgents: { when: ['reactsToEventIds'] }, notifications: { when: ['eventId'] }, scheduledTriggers: { when: [] },
};
const PEOPLE_AND_SCREENS = ['pages', 'uiAdapters', 'roles', 'apis'];

const list = (x: unknown): Node[] => (Array.isArray(x) ? x.filter((v) => v && typeof v === 'object') : []) as Node[];
const texts = (x: unknown): string[] => (Array.isArray(x) ? x : [x]).filter((v): v is string => typeof v === 'string' && v !== '');
const called = (x: Node) => String(x.name || x.label || x.title || x.id);

/** Every id an element says, at any depth. */
function idsIn(node: Node, into = new Set<string>()): Set<string> {
  for (const [field, value] of Object.entries(node)) for (const v of Array.isArray(value) ? value : [value]) {
    if (v && typeof v === 'object') idsIn(v as Node, into);
    else if (typeof v === 'string' && /.Ids?$/.test(field)) into.add(v);
  }
  return into;
}

export interface Timeline {
  slices: Slice[];
  /** The events no slice leaves or hears. */
  loose: Sticky[];
}

export function timeline(store: ModelStore): Timeline {
  const named = namedIn(store), reached = reaching(store);
  const contextOf = new Map<string, string>();
  for (const context of store.all('boundedContexts')) for (const [field, value] of Object.entries(context)) {
    if (/Ids$/.test(field)) for (const id of texts(value)) if (!contextOf.has(id)) contextOf.set(id, context.id);
  }
  const typeOf = new Map<string, string>();
  for (const type of store.types()) for (const e of store.all(type)) if (!typeOf.has(e.id)) typeOf.set(e.id, type);
  const fieldsOf = (...models: unknown[]) => models.flatMap(texts).slice(0, 1).flatMap((id) => list(store.get('models', id)?.fields).map((f) => String(f.name)));
  const sticky = (type: string, e: Element): Sticky => ({ id: e.id, name: called(e), type,
    contextId: contextOf.get(e.id) ?? texts(e.boundedContextId)[0] ?? texts(e.ownerBoundedContextId)[0],
    fields: fieldsOf(e.inputModelId, e.modelId, e.payloadModelId, e.integrationModelId) });

  const events = new Map<string, Sticky>();
  for (const type of EVENTS) for (const e of store.all(type)) if (!events.has(e.id)) events.set(e.id, sticky(type, e));
  const eventsOf = (ids: Iterable<string>) => [...new Set(ids)].flatMap((id) => events.get(id) ?? []);
  /** The events a field says, by id or by name; a name nobody declares is told as it is. */
  const said = (node: Node, fields: string[]): Sticky[] => fields.flatMap((field) => texts(node[field]).flatMap((text) => {
    if (events.has(text)) return [events.get(text)!];
    if (/Ids?$/.test(field)) return [];
    const ids = named(field, text);
    return ids.length ? eventsOf(ids) : [{ name: text.trim(), type: 'domainEvents', fields: [] }];
  }));
  /** An event that is published also leaves as the integration event that carries it. */
  const published = (left: Sticky[]) => [...left, ...store.all('integrationEvents')
    .filter((e) => left.some((x) => x.id && x.id === e.sourceDomainEventId)).flatMap((e) => events.get(e.id) ?? [])];

  const slices = new Map<string, Slice>();
  const slice = (kind: Slice['kind'], what: Sticky): Slice => {
    const s: Slice = { id: what.id!, kind, contextId: what.contextId, what, starters: [], leaves: [], hears: [], from: [], elements: [what.id!] };
    slices.set(s.id, s);
    return s;
  };
  const once = (into: Sticky[], more: Sticky[]) => { for (const x of more) if (!into.some((y) => y.id === x.id && y.name === x.name)) into.push(x); };
  const start = (s: Slice, type: string, e: Element, when: Sticky[] = []) => {
    if (s.starters.some((x) => x.id === e.id)) return;
    s.starters.push({ ...sticky(type, e), fields: [], when: when.map((x) => x.name) });
    s.elements.push(e.id);
    once(s.hears, when);
  };
  /** One slice after another for a reason that is not an event. */
  const then: [string, string][] = [];

  // nothing is changed or removed before it is created
  for (const a of store.all('aggregates')) { const [create, update, remove] = crudUseCaseIds(a.id); then.push([create, update], [create, remove], [update, remove]); }

  // what is asked for
  for (const u of store.all('useCases')) {
    const s = slice('command', sticky('useCases', u));
    // a scenario talks about events that others left
    s.leaves = published(eventsOf(reached({ ...u, scenarios: undefined })));
  }
  const commands = (ids: Set<string>) => [...ids].flatMap((id) => (typeOf.get(id) === 'useCases' ? slices.get(id) ?? [] : []));
  for (const u of store.all('useCases')) for (const s of commands(idsIn({ steps: u.steps }))) if (s.id !== u.id) { start(s, 'useCases', u); then.push([u.id, s.id]); }

  // what is looked at: the read models, and the queries that answer from somewhere else
  const readModels = store.all('readModels');
  for (const r of readModels) {
    const s = slice('read', sticky('readModels', r));
    const aggregate = store.get('aggregates', String(r.aggregateId ?? ''));
    if (aggregate) s.from.push(sticky('aggregates', aggregate));
  }
  for (const p of store.all('projections')) {
    const s = slices.get(String(p.readModelId ?? ''));
    if (!s) continue;
    s.elements.push(p.id);
    once(s.hears, eventsOf(idsIn({ handlers: p.handlers })));
    for (const x of store.all('subscriptions')) if (idsIn({ actions: x.actions }).has(p.id)) { s.elements.push(x.id); once(s.hears, said(x, ['eventName'])); }
    const aggregate = store.get('aggregates', String(p.sourceAggregateId ?? ''));
    if (aggregate) once(s.from, [sticky('aggregates', aggregate)]);
    const system = store.all('externalSystems').find((x) => list(x.tables).some((t) => t.id === p.sourceExternalTableId));
    if (system) once(s.from, [sticky('externalSystems', system)]);
  }
  const answers = new Map<string, Slice[]>(); // by query service, and by each of its queries
  for (const q of store.all('queryServices')) {
    const all = new Set<Slice>();
    for (const op of list(q.operations)) {
      const aggregate = store.all('aggregates').find((a) => a.modelId && a.modelId === op.outputModelId);
      // the same rule the code is written with: the read model with the shape of the rows
      const r = readModels.find((x) => (x.modelId && x.modelId === op.outputModelId) || (aggregate && x.aggregateId === aggregate.id));
      const s = r ? slices.get(r.id)! : slices.get(q.id) ?? slice('read', sticky('queryServices', q));
      if (!r && aggregate) once(s.from, [sticky('aggregates', aggregate)]);
      if (!s.elements.includes(q.id)) s.elements.push(q.id);
      all.add(s);
      answers.set(String(op.id), [s]);
    }
    answers.set(q.id, [...all]);
  }
  const queriesOf = new Map(store.all('queryServices').map((q) => [q.id, list(q.operations).map((op) => String(op.id))]));
  const lookedAt = (ids: Set<string>) => new Set([...ids].flatMap((id) => {
    if (typeOf.get(id) === 'readModels') return slices.get(id) ?? [];
    // naming a query of the service is more exact than naming the service
    return queriesOf.get(id)?.some((op) => ids.has(op)) ? [] : answers.get(id) ?? [];
  }));

  // people, screens and doors
  for (const type of [...PEOPLE_AND_SCREENS, 'aiAgents', 'rags']) for (const e of store.all(type)) {
    const ids = idsIn(e);
    for (const id of ids) if (typeOf.get(id) === 'buttonGroups') idsIn(store.get('buttonGroups', id)!, ids); // a set takes in what is added to it
    if (type === 'pages' || type === 'uiAdapters') for (const a of store.all('aggregates')) if (ids.has(a.id)) {
      // the screen of an aggregate: its list, its own actions and the three it is born with
      const born = crudUseCaseIds(a.id);
      for (const u of store.all('useCases')) if (u.rowActionForAggregateId === a.id || born.includes(u.id)) ids.add(u.id);
      for (const q of store.all('queryServices')) if (a.modelId && list(q.operations).some((op) => op.outputModelId === a.modelId)) ids.add(q.id);
    }
    if (type !== 'aiAgents') for (const s of commands(ids)) start(s, type, e);
    for (const s of lookedAt(ids)) start(s, type, e);
  }
  for (const context of store.all('boundedContexts')) for (const acl of list(context.acls)) {
    const system = store.get('externalSystems', String(acl.externalSystem ?? ''));
    if (system && String(acl.direction).toUpperCase() === 'INBOUND') for (const s of commands(new Set(texts(acl.translatedUseCaseIds)))) start(s, 'externalSystems', system);
  }

  // what acts on its own
  for (const [type, { when, announces }] of Object.entries(ON_ITS_OWN)) for (const e of store.all(type)) {
    const heard = said(e, when), steps = list(e.steps);
    const does = Object.fromEntries(Object.entries(e).filter(([field]) => !/^trigger/.test(field) && !when.includes(field)));
    const asked = commands(idsIn(does));
    for (const s of asked) { start(s, type, e, heard); if (slices.has(String(e.triggerUseCaseId))) then.push([String(e.triggerUseCaseId), s.id]); }
    const helpers = (step: Node, s: Slice) => { for (const [t, id] of [['roles', step.roleId], ['pages', step.formPageId]]) { const x = store.get(String(t), String(id ?? '')); if (x) start(s, String(t), x as Element); } };
    for (const step of steps) {
      const s = slices.get(String(step.targetUseCaseId ?? step.useCaseId ?? ''));
      if (!s) continue;
      helpers(step, s);
      for (const before of steps) if (texts(step.dependsOnStepIds).includes(String(before.id))) {
        const b = slices.get(String(before.targetUseCaseId ?? ''));
        if (b && b !== s) then.push([b.id, s.id]);
      }
    }
    const fills = type === 'flows' ? named('readModelName', String(e.readModelName ?? '')).flatMap((id) => slices.get(id) ?? []) : [];
    // the read model a flow fills may be only its name: it is created when generating
    if (type === 'flows' && e.archetype === 'MATERIALIZES' && !fills.length) fills.push(slice('read', {
      ...sticky(type, e), type: 'readModels', name: String(e.readModelName || called(e)), contextId: texts(e.targetBoundedContextId)[0], fields: texts(e.materializedFields) }));
    for (const s of fills) { s.elements.push(e.id); once(s.hears, heard); }
    const left = published([...said(e, announces ?? []), ...steps.flatMap((x) => said(x, ['emittedEventName']))]);
    const alone = steps.filter((x) => !x.targetUseCaseId && !x.useCaseId && x.roleId); // a task of a person, with no use case
    const feeds = type === 'subscriptions' && list(e.actions).some((a) => a.projectionId);
    if (left.length || alone.length || (heard.length && !asked.length && !fills.length && !feeds)) {
      const s = slice('automation', sticky(type, e));
      s.contextId ??= asked[0]?.contextId;
      s.leaves = left;
      s.hears = [...heard];
      for (const step of alone) helpers(step, s);
      for (const x of asked) then.push([x.id, s.id]);
    }
  }
  for (const a of store.all('eventAggregations')) {
    const s = slice('automation', sticky('eventAggregations', a));
    const ids = idsIn({ sources: a.sources });
    s.hears = [...eventsOf(ids)];
    s.leaves = published(said(a, ['integrationEventId', 'changedEventId']));
    for (const x of store.all('externalSystems')) if (list(x.tables).some((t) => ids.has(String(t.id)))) start(s, 'externalSystems', x);
  }
  const all = [...slices.values()], told = new Set(all.flatMap((s) => [...s.leaves, ...s.hears].map((e) => e.id)));
  return { slices: inOrder(all, then), loose: [...events.values()].filter((e) => !told.has(e.id)) };
}

/** What leaves an event goes before what hears it. A system may go round in circles: then, from where it is entered. */
function inOrder(slices: Slice[], then: [string, string][]): Slice[] {
  const key = (e: Sticky) => e.id ?? e.name;
  const hearing = new Map<string, Slice[]>();
  for (const s of slices) for (const e of s.hears) hearing.set(key(e), [...(hearing.get(key(e)) ?? []), s]);
  const byId = new Map(slices.map((s) => [s.id, s]));
  const next = new Map(slices.map((s) => [s, new Set<Slice>()]));
  const link = (a: Slice, b?: Slice) => { if (b && a !== b) next.get(a)!.add(b); };
  for (const s of slices) for (const e of s.leaves) for (const other of hearing.get(key(e)) ?? []) link(s, other);
  for (const [a, b] of then) if (byId.has(a)) link(byId.get(a)!, byId.get(b));

  const entered = new Set([...next.values()].flatMap((x) => [...x]));
  const from = [...slices.filter((s) => !entered.has(s)), ...slices.filter((s) => entered.has(s))];
  const open = new Set<Slice>(), seen = new Set<Slice>();
  const cut = (s: Slice) => {
    seen.add(s); open.add(s);
    for (const n of [...next.get(s)!]) if (open.has(n)) next.get(s)!.delete(n); else if (!seen.has(n)) cut(n);
    open.delete(s);
  };
  for (const s of from) if (!seen.has(s)) cut(s);
  const done = new Set<Slice>(), out: Slice[] = [];
  const place = (s: Slice) => {
    if (done.has(s)) return;
    done.add(s);
    for (const n of [...next.get(s)!].reverse()) place(n);
    out.unshift(s);
  };
  // only from what nothing comes before: each step stays next to its cause, and not at the end
  const after = new Set([...next.values()].flatMap((x) => [...x]));
  for (const s of from.filter((x) => !after.has(x)).reverse()) place(s);
  return out;
}
