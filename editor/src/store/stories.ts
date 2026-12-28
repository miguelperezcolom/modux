/**
 * Domain stories: how somebody does their work, sentence by sentence. Like the notes of a workshop,
 * who and what are only text until they are converted; a sentence becomes a use case.
 */
import { conversions, key, notesOf, type Conversion, type SketchKind, type SketchNote } from './sketches.js';
import type { ModelStore } from './store.js';

export interface StoryStep { activity?: string; noteId: string }
export interface Sentence { id: string; actorNoteId: string; activity?: string; objectNoteId?: string; then?: StoryStep[]; elementId?: string }

export const sentencesOf = (story: Record<string, unknown> | undefined): Sentence[] =>
  (Array.isArray(story?.sentences) ? story.sentences as Sentence[] : []);

/** What its use case is called after: «writes down» + «Loan». */
const act = (s: Sentence, notes: SketchNote[]) => [s.activity, notes.find((n) => n.id === s.objectNoteId)?.text].filter(Boolean).join(' ').trim();

/** What is not ours to do: another system does it. */
export const isElsewhere = (s: Sentence, notes: SketchNote[]) => notes.find((n) => n.id === s.actorNoteId)?.kind === 'EXTERNAL_SYSTEM';

export interface StoryConversions {
  /** Of the notes. */
  done: Conversion[];
  /** Of the sentences. */
  acts: Conversion[];
  /** What has no usable name, as it was written. */
  left: string[];
}

/** What converting the story would do, or those sentences with who and what they name, without doing it. */
export function storyConversions(store: ModelStore, story: Record<string, unknown>, sentenceIds?: string[]): StoryConversions {
  const notes = notesOf(story), chosen = sentencesOf(story).filter((s) => !sentenceIds || sentenceIds.includes(s.id));
  const named = new Set(chosen.flatMap((s) => [s.actorNoteId, s.objectNoteId, ...(s.then ?? []).map((x) => x.noteId)]));
  const who = conversions(store, sentenceIds ? notes.filter((n) => named.has(n.id)) : notes);
  const what = conversions(store, chosen.filter((s) => !isElsewhere(s, notes))
    .map((s) => ({ id: s.id, kind: 'COMMAND' as const, text: act(s, notes), ...(s.elementId ? { elementId: s.elementId } : {}) })));
  return { done: who.done, acts: what.done, left: [...who.left, ...what.left].map((n) => n.text) };
}

export interface Told { who: string; activity: string; what: string; andThen?: string; whom?: string }

/** A sentence as it is typed. Who and what are those of the story when they are already in it. */
export function sentenceFrom(told: Told, notes: SketchNote[], nextId: () => string): { notes: SketchNote[]; sentence: Sentence } | null {
  const fresh: SketchNote[] = [];
  const note = (text: string, kind: SketchKind) => {
    const found = [...notes, ...fresh].find((n) => key(n.text) === key(text) && key(text));
    if (found) return found.id;
    const made = { id: nextId(), kind, text: text.trim() };
    fresh.push(made);
    return made.id;
  };
  if (!told.who.trim() || !told.activity.trim()) return null;
  const actorNoteId = note(told.who, 'ACTOR'), objectNoteId = told.what.trim() ? note(told.what, 'WORK_OBJECT') : undefined;
  const then = told.whom?.trim() ? [{ ...(told.andThen?.trim() ? { activity: told.andThen.trim() } : {}), noteId: note(told.whom, 'ACTOR') }] : undefined;
  return { notes: fresh, sentence: { id: nextId(), actorNoteId, activity: told.activity.trim(), ...(objectNoteId ? { objectNoteId } : {}), ...(then ? { then } : {}) } };
}
