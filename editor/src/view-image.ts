/** A view as an image, for the documents that tell it: what the canvas draws, without what is only for editing. */
import './modux-canvas.js';
import type { Point, Scene } from './scene.js';

const SVG = 'http://www.w3.org/2000/svg';
const MARGIN = 24;
/** What only says how to edit, or nothing: it would be noise in the diff of the file. */
const EDITING = ['pointer-events', 'data-node-id', 'data-edge-ink'];
/** Who each drawn thing is, when whoever takes the image has to find it there. */
const NAMED = { 'data-node-id': 'data-node', 'data-edge-ink': 'data-edge' };

/**
 * The SVG of that scene. Drawn by a canvas of its own, off the screen: the one on the screen has a
 * selection, a hovered element and perhaps a dark theme. {@code shows} is what the view shows, each id
 * with its name: whoever reads the image knows from it whether the model has changed since. {@code named}
 * leaves in each box and line its id.
 */
export async function viewImage(scene: Scene, edgePoints: Record<string, Point[]>, shows: Record<string, string>, named = false): Promise<string | null> {
  const nodes = scene.nodes;
  if (!nodes.length) return null;
  const canvas = document.createElement('modux-canvas');
  canvas.archimate = true;
  canvas.scene = scene;
  canvas.edgePoints = edgePoints;
  canvas.setAttribute('aria-hidden', 'true');
  canvas.style.cssText = 'position: fixed; left: -4000px; top: 0; width: 800px; height: 600px; visibility: hidden';
  document.body.append(canvas);
  try {
    while (!(await canvas.updateComplete)); // a first drawing may ask for another
    const drawn = canvas.renderRoot.querySelector('svg.main')!;
    const xs = nodes.flatMap((n) => [n.x - n.w / 2, n.x + n.w / 2]);
    const ys = nodes.flatMap((n) => [n.y - n.h / 2, n.y + n.h / 2]);
    for (const p of Object.values(edgePoints).flat()) { xs.push(p.x); ys.push(p.y); }
    for (const edge of drawn.querySelectorAll<SVGGElement>('g[data-edge-ink]')) {
      const bounds = edge.getBBox();
      xs.push(bounds.x, bounds.x + bounds.width);
      ys.push(bounds.y, bounds.y + bounds.height);
    }
    const [x, y] = [Math.floor(Math.min(...xs)) - MARGIN, Math.floor(Math.min(...ys)) - MARGIN];
    const [w, h] = [Math.ceil(Math.max(...xs)) + MARGIN - x, Math.ceil(Math.max(...ys)) + MARGIN - y];

    const image = document.createElementNS(SVG, 'svg');
    for (const [name, value] of Object.entries({
      viewBox: `${x} ${y} ${w} ${h}`, width: w, height: h, 'font-family': 'ui-sans-serif, system-ui, sans-serif', 'data-shows': JSON.stringify(shows),
    })) image.setAttribute(name, String(value));
    const paper = document.createElementNS(SVG, 'rect');
    for (const [name, value] of Object.entries({ x, y, width: w, height: h, fill: '#ffffff' })) paper.setAttribute(name, String(value));
    const defs = document.createElementNS(SVG, 'defs');
    const inks = [...drawn.querySelectorAll('g[data-node-id], g[data-edge-ink]')];
    // only the ends some line has
    const used = new Set(inks.flatMap((g) => [...g.querySelectorAll('[marker-start], [marker-end]')])
      .flatMap((l) => [l.getAttribute('marker-start'), l.getAttribute('marker-end')]).map((m) => /^url\(#(.+)\)$/.exec(m ?? '')?.[1]));
    defs.append(...[...drawn.querySelectorAll('marker')].filter((m) => used.has(m.id)).map((m) => m.cloneNode(true)));
    image.append(defs, paper, ...inks.map((g) => g.cloneNode(true)));
    if (named) for (const [from, to] of Object.entries(NAMED))
      for (const g of image.querySelectorAll(`:scope > [${from}]`)) g.setAttribute(to, g.getAttribute(from)!);
    clean(image);
    return `${new XMLSerializer().serializeToString(image)}\n`;
  } finally {
    canvas.remove();
  }
}

function clean(image: Element) {
  const leftovers: ChildNode[] = [];
  const walk = document.createTreeWalker(image, NodeFilter.SHOW_COMMENT | NodeFilter.SHOW_TEXT);
  while (walk.nextNode()) {
    const node = walk.currentNode as CharacterData;
    if (node.nodeType === Node.COMMENT_NODE || !node.data.trim()) leftovers.push(node);
    else node.data = node.data.trim();
  }
  leftovers.forEach((n) => n.remove());
  image.querySelectorAll('title').forEach((t) => t.remove());
  for (const element of image.querySelectorAll('*')) {
    for (const { name, value } of [...element.attributes]) {
      if (!value || EDITING.includes(name)) element.removeAttribute(name);
      else if (Object.values(NAMED).includes(name)) continue;
      else element.setAttribute(name, plain(value).replace(/\s*cursor:[^;]*;?/, ''));
    }
    // one element to a line: a change in the view is read in its diff
    if (element.parentNode === image) element.before('\n');
  }
}

/** The colours of the light theme: outside the editor there is no theme to take them from. */
function plain(value: string): string {
  return value.replace(/var\(--[\w-]+,\s*((?:[^()]|\([^()]*\))*)\)/g, '$1');
}
