/** The notes of a workshop, and turning them into elements: each command is one gesture, and is undone at once. */
import { t } from '../../i18n/index.js';
import { conversions, notesOf, type Conversion, type SketchNote } from '../sketches.js';
import { sentencesOf, storyConversions, type Sentence } from '../stories.js';
import { CommandError, type Handler } from '../spec.js';
import type { Element, ModelStore } from '../store.js';
import { ACTOR_COMMANDS } from './actors.js';
import { CORE_COMMANDS } from './core.js';
import { EXTERNAL_COMMANDS } from './externals.js';
import { GENERIC_COMMANDS } from './generic.js';
import { MODEL_COMMANDS } from './models.js';

/** Born as when they are drawn, with what each needs. */
const BORN: Record<string, (id: string, name: string, policy: boolean) => [Handler, Record<string, unknown>]> = {
  domainEvents: (id, name) => [CORE_COMMANDS['add-domain-event'], { id, name }],
  useCases: (id, name, policy) => [CORE_COMMANDS['add-use-case'], { id, name, policy }],
  aggregates: (id, name) => [CORE_COMMANDS['add-aggregate'], { id, name }],
  readModels: (id, name) => [CORE_COMMANDS['add-read-model'], { id, name }],
  roles: (id, name) => [ACTOR_COMMANDS['add-actor'], { id, name }],
  externalSystems: (id, name) => [EXTERNAL_COMMANDS['add-external-system'], { id, name }],
  models: (id, name) => [MODEL_COMMANDS['add-model'], { id, name }],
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
const storyOf = (store: ModelStore, id: unknown): Element => {
  const story = store.get('stories', String(id));
  if (!story) throw new CommandError(t('store.unknown.element', { id: `stories/${id}` }));
  return story;
};
/** Makes what was not in the model, in the context of the board it comes from. */
const make = (store: ModelStore, done: Conversion[], boundedContextId: unknown) => {
  for (const c of done) if (c.isNew) {
    const [born, command] = BORN[c.type](c.elementId, c.name, c.policy);
    born(store, { kind: 'convert-sketches', ...command });
    // the words of the note, when its name had to be another one; a model has nowhere to keep them
    if (c.name !== c.text && c.type !== 'models') store.patch(c.type, c.elementId, { [c.type === 'useCases' || c.type === 'aggregates' ? 'title' : 'description']: c.text });
    if (boundedContextId) settle(store, c.type, c.elementId, String(boundedContextId));
  }
};
const pointing = <T extends { id: string }>(items: T[], done: Conversion[]): T[] =>
  items.map((x) => { const c = done.find((d) => d.noteId === x.id); return c ? { ...x, elementId: c.elementId } : x; });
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
    make(store, done, workshop.boundedContextId);
    store.patch('workshops', workshop.id, { notes: pointing(notes, done) });
  },

  /** What is told, at the end of the story: a sentence written, or a whole one brought from another tool. */
  'add-to-story': (store, { id, notes, sentences }) => {
    const story = storyOf(store, id), known = notesOf(story), told = sentencesOf(story);
    const all = [...known, ...((notes ?? []) as SketchNote[]).filter((n) => !known.some((x) => x.id === n.id))];
    const said = [...told, ...((sentences ?? []) as Sentence[]).filter((s) => !told.some((x) => x.id === s.id))];
    const has = (note?: string) => !note || all.some((n) => n.id === note);
    if (said.some((s) => !s.actorNoteId || !has(s.actorNoteId) || !has(s.objectNoteId) || (s.then ?? []).some((x) => !has(x.noteId))))
      throw new CommandError(t('store.error.fieldNotFound', { field: `stories/${story.id}: notes` }));
    store.patch('stories', story.id, { notes: all, sentences: said });
  },

  /** Each note becomes an element and each sentence a use case, allowed to who does it. */
  'convert-story': (store, { id, sentenceIds }) => {
    const story = storyOf(store, id), { done, acts } = storyConversions(store, story, sentenceIds as string[] | undefined);
    make(store, [...done, ...acts], story.boundedContextId);
    const notes = pointing(notesOf(story), done), sentences = pointing(sentencesOf(story), acts);
    store.patch('stories', story.id, { notes, sentences });
    // only what is born here: who may use what was already there is not decided by a story
    const born = new Set(acts.filter((a) => a.isNew).map((a) => a.elementId));
    for (const s of sentences) {
      const role = notes.find((n) => n.id === s.actorNoteId)?.elementId;
      if (s.elementId && born.has(s.elementId) && role && store.has('roles', role)) store.addToList('roles', role, 'allowedUseCaseIds', s.elementId);
    }
  },

  /** Where its notes go: also those already converted that are in no context. */
  'set-sketches-context': (store, { id, boundedContextId }) => {
    const type = store.has('stories', String(id)) ? 'stories' : 'workshops', board = type === 'stories' ? storyOf(store, id) : workshopOf(store, id);
    if (boundedContextId && !store.has('boundedContexts', boundedContextId)) throw new CommandError(t('store.unknown.context', { id: boundedContextId }));
    store.patch(type, board.id, { boundedContextId: boundedContextId || undefined });
    if (!boundedContextId) return;
    for (const { elementId } of [...notesOf(board), ...sentencesOf(board)]) {
      const type = elementId && Object.keys(IN_CONTEXT).find((x) => store.has(x, elementId));
      if (type) settle(store, type, elementId, boundedContextId);
    }
  },
};

/** What is deleted is let go: its note is a sketch again, with what was written in it. */
export function letGo(store: ModelStore): void {
  const gone = new Set(store.changes().deleted.map((x) => x.id).filter((id) => !store.types().some((type) => store.has(type, id))));
  if (!gone.size) return;
  const lost = (x: { elementId?: string }) => !!x.elementId && gone.has(x.elementId);
  const free = <T extends { elementId?: string }>(items: T[]) => items.map((x) => { if (!lost(x)) return x; const { elementId: _, ...sketch } = x; return sketch as T; });
  for (const type of ['workshops', 'stories']) for (const w of store.all(type)) {
    if (gone.has(String(w.boundedContextId))) store.patch(type, w.id, { boundedContextId: undefined });
    if (notesOf(w).some(lost)) store.patch(type, w.id, { notes: free(notesOf(w)) });
    if (sentencesOf(w).some(lost)) store.patch(type, w.id, { sentences: free(sentencesOf(w)) });
  }
}
