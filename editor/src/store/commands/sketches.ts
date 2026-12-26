/** The notes of a workshop, and turning them into elements: each command is one gesture, and is undone at once. */
import { t } from '../../i18n/index.js';
import { conversions, notesOf, type SketchNote } from '../sketches.js';
import { CommandError, type Handler } from '../spec.js';
import type { Element, ModelStore } from '../store.js';
import { ACTOR_COMMANDS } from './actors.js';
import { CORE_COMMANDS } from './core.js';
import { EXTERNAL_COMMANDS } from './externals.js';
import { GENERIC_COMMANDS } from './generic.js';

/** Born as when they are drawn, with what each needs. */
const BORN: Record<string, (id: string, name: string, policy: boolean) => [Handler, Record<string, unknown>]> = {
  domainEvents: (id, name) => [CORE_COMMANDS['add-domain-event'], { id, name }],
  useCases: (id, name, policy) => [CORE_COMMANDS['add-use-case'], { id, name, policy }],
  aggregates: (id, name) => [CORE_COMMANDS['add-aggregate'], { id, name }],
  readModels: (id, name) => [CORE_COMMANDS['add-read-model'], { id, name }],
  roles: (id, name) => [ACTOR_COMMANDS['add-actor'], { id, name }],
  externalSystems: (id, name) => [EXTERNAL_COMMANDS['add-external-system'], { id, name }],
  requirements: (id, name) => [GENERIC_COMMANDS['add-element'], { type: 'requirements', id, name }],
  decisions: (id, name) => [GENERIC_COMMANDS['add-element'], { type: 'decisions', id, name }],
};
/** What belongs to a context, and the list where the context says so. */
const IN_CONTEXT: Record<string, string> = { domainEvents: 'domainEventIds', useCases: 'useCaseIds', aggregates: 'aggregateIds', readModels: 'readModelIds' };

const workshopOf = (store: ModelStore, id: unknown): Element => {
  const workshop = store.get('workshops', String(id));
  if (!workshop) throw new CommandError(t('store.unknown.element', { id: `workshops/${id}` }));
  return workshop;
};
/** Puts an element in a context, unless it is already in one. */
const settle = (store: ModelStore, type: string, id: string, boundedContextId: string) => {
  if (!IN_CONTEXT[type] || store.get(type, id)?.boundedContextId || store.findByListMember('boundedContexts', IN_CONTEXT[type], id)) return;
  CORE_COMMANDS['set-element-context'](store, { kind: 'set-element-context', type, id, boundedContextId });
};

export const SKETCH_COMMANDS: Record<string, Handler> = {
  'add-sketches': (store, { id, notes }) => {
    const workshop = workshopOf(store, id), now = notesOf(workshop);
    store.patch('workshops', workshop.id, { notes: [...now, ...(notes as SketchNote[]).filter((n) => !now.some((x) => x.id === n.id))] });
  },

  'convert-sketches': (store, { id, noteIds, settles }) => {
    const workshop = workshopOf(store, id), notes = notesOf(workshop);
    const { done } = conversions(store, notes.filter((n) => (noteIds as string[]).includes(n.id)), settles);
    for (const c of done) if (c.isNew) {
      const [born, command] = BORN[c.type](c.elementId, c.name, c.policy);
      born(store, { kind: 'convert-sketches', ...command });
      // the words of the note, when its name had to be another one
      if (c.name !== c.text) store.patch(c.type, c.elementId, { [c.type === 'useCases' || c.type === 'aggregates' ? 'title' : 'description']: c.text });
      if (workshop.boundedContextId) settle(store, c.type, c.elementId, String(workshop.boundedContextId));
    }
    store.patch('workshops', workshop.id, {
      notes: notes.map((n) => { const c = done.find((x) => x.noteId === n.id); return c ? { ...n, elementId: c.elementId } : n; }),
    });
  },

  /** Where its notes go: also those already converted that are in no context. */
  'set-sketches-context': (store, { id, boundedContextId }) => {
    const workshop = workshopOf(store, id);
    if (boundedContextId && !store.has('boundedContexts', boundedContextId)) throw new CommandError(t('store.unknown.context', { id: boundedContextId }));
    store.patch('workshops', workshop.id, { boundedContextId: boundedContextId || undefined });
    if (!boundedContextId) return;
    for (const { elementId } of notesOf(workshop)) {
      const type = elementId && Object.keys(IN_CONTEXT).find((x) => store.has(x, elementId));
      if (type) settle(store, type, elementId, boundedContextId);
    }
  },
};

/** What is deleted is let go: its note is a sketch again, with what was written in it. */
export function letGo(store: ModelStore): void {
  const gone = new Set(store.changes().deleted.map((x) => x.id).filter((id) => !store.types().some((type) => store.has(type, id))));
  if (!gone.size) return;
  for (const w of store.all('workshops')) {
    if (gone.has(String(w.boundedContextId))) store.patch('workshops', w.id, { boundedContextId: undefined });
    const notes = notesOf(w);
    if (notes.some((n) => n.elementId && gone.has(n.elementId)))
      store.patch('workshops', w.id, { notes: notes.map((n) => { if (!n.elementId || !gone.has(n.elementId)) return n; const { elementId: _, ...sketch } = n; return sketch; }) });
  }
}
