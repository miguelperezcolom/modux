/**
 * Stories drawn with Egon.io (`.egn`, or `.dst` in its older versions): a drawing of shapes and
 * arrows, where the arrows that leave an actor have the number of their sentence.
 */
import { key, type SketchKind, type SketchNote } from './sketches.js';
import type { Sentence, StoryStep } from './stories.js';

interface Shape { type?: string; id?: string; name?: string; text?: string; number?: number | string | null; source?: string; target?: string }
export interface EgonStory {
  description?: string;
  notes: SketchNote[];
  sentences: Sentence[];
  /** Arrows in no sentence and groups: what a story has no place for. */
  left: number;
}

const parsed = (value: unknown): unknown => { try { return typeof value === 'string' ? JSON.parse(value) : value; } catch { return undefined; } };
const ACTOR = 'domainStory:actor', OBJECT = 'domainStory:workObject';

/** `null` when it is not a story of Egon. */
export function readEgon(text: string, nextId: () => string): EgonStory | null {
  const file = parsed(text) as { dst?: unknown; domainStory?: unknown } | unknown[] | undefined;
  if (!file || typeof file !== 'object') return null;
  const story = Array.isArray(file) ? file : parsed(file.domainStory ?? file.dst) as { businessObjects?: unknown; description?: string } | unknown[] | undefined;
  const list = Array.isArray(story) ? story : story?.businessObjects;
  if (!Array.isArray(list)) return null;
  const shapes = list.filter((x): x is Shape => !!x && typeof x === 'object');
  const told = shapes.filter((x) => x.type?.startsWith('domainStory:'));
  if (!told.length) return null;

  const notes: SketchNote[] = [], noteOf = new Map<string, string>(), actors = new Set<string>();
  for (const x of told) {
    const actor = x.type!.startsWith(ACTOR);
    if (!x.id || (!actor && !x.type!.startsWith(OBJECT))) continue;
    const icon = x.type!.slice((actor ? ACTOR : OBJECT).length);
    const kind: SketchKind = !actor ? 'WORK_OBJECT' : icon === 'System' ? 'EXTERNAL_SYSTEM' : 'ACTOR';
    // what has no name is called as its picture
    const name = String(x.name ?? '').replace(/\s+/g, ' ').trim() || icon;
    const same = notes.find((n) => n.kind === kind && key(n.text) === key(name));
    const note = same ?? { id: nextId(), kind, text: name };
    if (!same) notes.push(note);
    noteOf.set(x.id, note.id);
    if (actor) actors.add(x.id);
  }

  const arrows = told.filter((x) => x.type === 'domainStory:activity' && noteOf.has(x.source ?? '') && noteOf.has(x.target ?? ''));
  const order = (x: Shape) => (x.number === null || x.number === undefined || x.number === '' || Number.isNaN(Number(x.number)) ? Infinity : Number(x.number));
  const words = (x: Shape) => { const said = String(x.name ?? '').replace(/\s+/g, ' ').trim(); return said ? { activity: said } : {}; };
  const used = new Set<Shape>();
  const sentences = arrows.filter((x) => actors.has(x.source!)).map((x, i) => ({ x, i })).sort((a, b) => (order(a.x) === order(b.x) ? a.i - b.i : order(a.x) - order(b.x))).map(({ x }): Sentence => {
    used.add(x);
    const then: StoryStep[] = [], queue = [x.target!];
    // from thing to thing, until somebody has it
    while (queue.length) {
      const at = queue.shift()!;
      if (actors.has(at)) continue;
      for (const next of arrows) if (next.source === at && !used.has(next)) { used.add(next); then.push({ ...words(next), noteId: noteOf.get(next.target!)! }); queue.push(next.target!); }
    }
    return { id: nextId(), actorNoteId: noteOf.get(x.source!)!, ...words(x), objectNoteId: noteOf.get(x.target!)!, ...(then.length ? { then } : {}) };
  });

  const info = Array.isArray(story) ? (shapes.find((x) => 'info' in x) as { info?: string } | undefined)?.info : story?.description;
  const said = [info, ...told.filter((x) => x.type === 'domainStory:textAnnotation').map((x) => x.text ?? x.name)].map((x) => String(x ?? '').trim()).filter(Boolean).join('\n');
  const left = told.filter((x) => x.type === 'domainStory:activity' && !used.has(x)).length + told.filter((x) => x.type === 'domainStory:group').length;
  return { ...(said ? { description: said } : {}), notes, sentences, left };
}
