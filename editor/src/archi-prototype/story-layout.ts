/** Where everything goes in the drawing of a story: people once, and things once per sentence, as they are told. */
import type { SketchNote } from '../store/sketches.js';
import type { Sentence } from '../store/stories.js';

export interface StoryNode { id: string; note: SketchNote; /** The sentences it is in. */ told: number[]; x: number; y: number; w: number; h: number }
export interface StoryLine { id: string; sentence: number; /** The one with the number. */ first: boolean; from: string; to: string; text: string; points: { x: number; y: number }[]; label?: { x: number; y: number; w: number; h: number } }
export interface StoryDrawing { nodes: StoryNode[]; lines: StoryLine[]; w: number; h: number }

const isWho = (n: SketchNote) => n.kind === 'ACTOR' || n.kind === 'EXTERNAL_SYSTEM';
const W = 120, H = 74, LINE = 15;

/** What there is to draw, before it has a place. */
export function storyGraph(notes: SketchNote[], sentences: Sentence[]): { nodes: StoryNode[]; lines: StoryLine[] } {
  const nodes = new Map<string, StoryNode>(), lines: StoryLine[] = [], byId = new Map(notes.map((n) => [n.id, n]));
  sentences.forEach((s, i) => {
    const node = (noteId: string | undefined) => {
      const note = noteId && byId.get(noteId);
      if (!note) return undefined;
      const id = isWho(note) ? note.id : `${s.id}/${note.id}`, found = nodes.get(id) ?? { id, note, told: [], x: 0, y: 0, w: W, h: H };
      if (!found.told.includes(i)) found.told.push(i);
      nodes.set(id, found);
      return id;
    };
    let from = node(s.actorNoteId);
    const go = (noteId: string | undefined, text: string | undefined, first: boolean) => {
      const to = node(noteId);
      if (from && to) lines.push({ id: `${s.id}/${lines.length}`, sentence: i, first, from, to, text: `${first ? `${i + 1}. ` : ''}${text ?? ''}`.trim(), points: [] });
      from = to ?? from;
    };
    // what is done with nothing is told next to who does it
    if (s.objectNoteId) go(s.objectNoteId, s.activity, true);
    (s.then ?? []).forEach((x, n) => go(x.noteId, !s.objectNoteId && !n ? [s.activity, x.activity].filter(Boolean).join(' ') : x.activity, !s.objectNoteId && !n));
  });
  return { nodes: [...nodes.values()], lines };
}

/** The same story gives always the same drawing: nobody has to place anything. */
export async function layStory(notes: SketchNote[], sentences: Sentence[]): Promise<StoryDrawing> {
  const { nodes, lines } = storyGraph(notes, sentences);
  if (!nodes.length) return { nodes, lines, w: 0, h: 0 };
  const { default: ELK } = await import('elkjs/lib/elk.bundled.js');
  type Laid = { width?: number; height?: number; children?: { id: string; x?: number; y?: number }[]; edges?: { id: string; sections?: { startPoint: { x: number; y: number }; endPoint: { x: number; y: number }; bendPoints?: { x: number; y: number }[] }[]; labels?: { x?: number; y?: number; width?: number; height?: number }[] }[] };
  const laid = await new ELK().layout({
    id: 'story',
    layoutOptions: {
      'elk.algorithm': 'layered', 'elk.direction': 'RIGHT', 'elk.edgeRouting': 'ORTHOGONAL', 'elk.spacing.nodeNode': '30', 'elk.layered.spacing.nodeNodeBetweenLayers': '34',
      'elk.spacing.edgeEdge': '14', 'elk.spacing.edgeNode': '16', 'elk.spacing.edgeLabel': '4', 'elk.edgeLabels.inline': 'true', 'elk.layered.considerModelOrder.strategy': 'NODES_AND_EDGES',
      // it is read from who starts
      'elk.layered.cycleBreaking.strategy': 'MODEL_ORDER',
    },
    children: nodes.map((n) => ({ id: n.id, width: n.w, height: n.h })),
    edges: lines.map((l) => ({ id: l.id, sources: [l.from], targets: [l.to], labels: l.text ? [{ text: l.text, width: Math.min(260, l.text.length * 6.6 + 12), height: LINE + 4 }] : [] })),
  } as never) as Laid;
  const at = new Map(laid.children?.map((c) => [c.id, c])), routed = new Map(laid.edges?.map((e) => [e.id, e]));
  return {
    w: laid.width ?? 0, h: laid.height ?? 0,
    nodes: nodes.map((n) => ({ ...n, x: at.get(n.id)?.x ?? 0, y: at.get(n.id)?.y ?? 0 })),
    lines: lines.map((l) => {
      const e = routed.get(l.id), way = e?.sections?.[0], label = e?.labels?.[0];
      return { ...l, points: way ? [way.startPoint, ...(way.bendPoints ?? []), way.endPoint] : [], ...(label ? { label: { x: label.x ?? 0, y: label.y ?? 0, w: label.width ?? 0, h: label.height ?? 0 } } : {}) };
    }),
  };
}
