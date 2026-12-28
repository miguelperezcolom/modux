/**
 * Sketches: the notes of a workshop, and what each becomes. A note is only text until it is
 * converted; from then on it points at the element, so there is nothing to keep in step.
 */
import type { ModelStore } from './store.js';

export const SKETCH_KINDS = ['EVENT', 'COMMAND', 'POLICY', 'ACTOR', 'AGGREGATE', 'READ_MODEL', 'EXTERNAL_SYSTEM', 'HOTSPOT'] as const;
/** What a story talks about: who, and with what. */
export const STORY_KINDS = ['ACTOR', 'EXTERNAL_SYSTEM', 'WORK_OBJECT', 'AGGREGATE'] as const;
type BoardKind = (typeof SKETCH_KINDS)[number];
export type SketchKind = BoardKind | 'WORK_OBJECT';
export interface SketchNote { id: string; kind: SketchKind; text: string; elementId?: string; /** At the same moment as the one before. */ together?: boolean }
/** What a question may end in. */
export type Settles = 'requirements' | 'decisions';

export const notesOf = (workshop: Record<string, unknown> | undefined): SketchNote[] =>
  (Array.isArray(workshop?.notes) ? workshop.notes as SketchNote[] : []);

/** The timeline: each moment, with what happens in it. */
export function momentsOf(notes: SketchNote[]): SketchNote[][] {
  const moments: SketchNote[][] = [];
  for (const n of notes) if (n.together && moments.length) moments[moments.length - 1].push(n); else moments.push([n]);
  return moments;
}
const inOrder = (moments: SketchNote[][]): SketchNote[] =>
  moments.flatMap((m) => m.map((n, i) => { const { together: _, ...note } = n; return i ? { ...note, together: true } : note; }));

/**
 * The notes with one of them elsewhere: in the moment `at`, or in one of its own just before it
 * (`at` one past the last: at the end). Moments are counted as they are now, with the note still there.
 */
export function placed(notes: SketchNote[], id: string, at: number, into: boolean): SketchNote[] {
  const note = notes.find((n) => n.id === id);
  if (!note) return notes;
  const moments = momentsOf(notes).map((m) => m.filter((n) => n.id !== id));
  if (into && moments[at]) moments[at].push(note); else moments.splice(at, 0, [note]);
  return inOrder(moments.filter((m) => m.length));
}
/** Without one: what shared its moment stays in it. */
export const without = (notes: SketchNote[], id: string): SketchNote[] => inOrder(momentsOf(notes).map((m) => m.filter((n) => n.id !== id)).filter((m) => m.length));

interface Target {
  type: string;
  prefix: string;
  /** Where else the same thing may already be. */
  also?: string[];
  /** Where it is looked for first. */
  before?: string[];
  /** Its classes are named after it, so its name is an identifier. */
  code?: boolean;
  policy?: boolean;
}
const TARGETS: Record<Exclude<SketchKind, 'HOTSPOT'>, Target> = {
  EVENT: { type: 'domainEvents', prefix: 'event', also: ['integrationEvents', 'applicationEvents'], code: true },
  COMMAND: { type: 'useCases', prefix: 'uc', code: true, policy: false },
  POLICY: { type: 'useCases', prefix: 'policy', code: true, policy: true },
  ACTOR: { type: 'roles', prefix: 'role' },
  AGGREGATE: { type: 'aggregates', prefix: 'agg', code: true },
  READ_MODEL: { type: 'readModels', prefix: 'rm', code: true },
  EXTERNAL_SYSTEM: { type: 'externalSystems', prefix: 'ext' },
  // an aggregate has a model with its name: the thing is the aggregate
  WORK_OBJECT: { type: 'models', prefix: 'model', before: ['aggregates', 'entities'], code: true },
};
const SETTLED: Record<Settles, Target> = { requirements: { type: 'requirements', prefix: 'req' }, decisions: { type: 'decisions', prefix: 'adr' } };

const plain = (text: string) => text.normalize('NFD').replace(/[\u0300-\u036f]/g, '');
const words = (text: string) => plain(text).split(/[^\p{L}\p{N}]+/u).filter(Boolean);
/** The same thing however it is written: `Prestar libro`, `PrestarLibro`, `prestar-libro`. */
export const key = (text: unknown) => words(String(text ?? '')).join('').toLowerCase();
const pascal = (text: string) => words(text).map((w) => w[0].toUpperCase() + w.slice(1)).join('');

export interface Conversion {
  noteId: string;
  type: string;
  elementId: string;
  name: string;
  /** As it was written. */
  text: string;
  policy: boolean;
  /** It was not in the model. */
  isNew: boolean;
}

/**
 * What converting those notes would do, without doing it. The same notes give always the same, so
 * who asks for it knows beforehand which elements there will be.
 */
export function conversions(store: ModelStore, notes: SketchNote[], settles?: Settles): { done: Conversion[]; left: SketchNote[] } {
  const done: Conversion[] = [], left: SketchNote[] = [];
  const taken = new Set(store.types().flatMap((type) => store.all(type).map((e) => e.id)));
  for (const note of notes) {
    if (note.elementId) continue;
    const target = note.kind === 'HOTSPOT' ? settles && SETTLED[settles] : TARGETS[note.kind];
    const text = (note.text ?? '').trim(), wanted = key(text);
    // free names keep what was written, but what ends up in files cannot have everything
    const name = !target || !target.code ? (target && note.kind !== 'HOTSPOT' ? text.replace(/["'`${}<>;|&#*%=![\]^~?\\/]+/g, ' ').replace(/\s+/g, ' ').trim() : text) : pascal(text);
    if (!target || !wanted || (target.code && !/^\p{L}/u.test(name))) { left.push(note); continue; }
    const policy = target.policy === true;
    const same = (e: Record<string, unknown>) => (key(e.name) === wanted || key(e.title) === wanted) && (target.policy === undefined || (e.policy === true) === policy);
    const found = [...(target.before ?? []), target.type, ...(target.also ?? [])].map((type) => ({ type, e: store.all(type).find(same) })).find((x) => x.e);
    if (found) { done.push({ noteId: note.id, type: found.type, elementId: found.e!.id, name: String(found.e!.name ?? found.e!.id), text, policy, isNew: false }); continue; }
    const twin = done.find((d) => d.isNew && d.type === target.type && d.policy === policy && key(d.text) === wanted);
    if (twin) { done.push({ ...twin, noteId: note.id, isNew: false }); continue; }
    const slug = words(text).join('-').toLowerCase().replace(/[^a-z0-9-]+/g, '').replace(/^-+|-+$/g, '').slice(0, 48);
    const base = `${target.prefix}-${slug || note.id}`;
    let elementId = base;
    for (let n = 2; taken.has(elementId); n++) elementId = `${base}-${n}`;
    taken.add(elementId);
    done.push({ noteId: note.id, type: target.type, elementId, name, text, policy, isNew: true });
  }
  return { done, left };
}

/** How a line says the kind of its note. In every language of the editor: a list may not be in the one it is in now. */
const SAID: Record<BoardKind, string[]> = {
  EVENT: ['event', 'domain event', 'evento', 'evento de dominio'],
  COMMAND: ['command', 'use case', 'comando', 'caso de uso'],
  POLICY: ['policy', 'política'],
  ACTOR: ['actor', 'role', 'rol'],
  AGGREGATE: ['aggregate', 'agregado'],
  READ_MODEL: ['read model', 'lectura', 'modelo de lectura'],
  EXTERNAL_SYSTEM: ['external system', 'system', 'sistema externo', 'sistema'],
  HOTSPOT: ['hotspot', 'question', 'duda', 'pregunta', 'duda (hotspot)'],
};
const CALLED = new Map(SKETCH_KINDS.flatMap((kind) => SAID[kind].map((name) => [key(name), kind] as const)));

/** One note per line. `Event: Book lent` says its kind; a line that does not say it is of `kind`. With `+`, it goes with the one before. */
export function notesIn(text: string, kind: SketchKind): { kind: SketchKind; text: string; together?: true }[] {
  return text.split('\n').map((line) => line.trim()).filter(Boolean).flatMap((written) => {
    const together = /^\+\s/.test(written) ? { together: true as const } : {};
    const line = written.replace(/^(?:[-*•+]|\d+[.)])\s+/, '').trim();
    if (!line) return [];
    const at = line.indexOf(':');
    const said = at > 0 ? CALLED.get(key(line.slice(0, at))) : undefined;
    const rest = line.slice(at + 1).trim();
    return [{ ...(said && rest ? { kind: said, text: rest } : { kind, text: line }), ...together }];
  });
}
