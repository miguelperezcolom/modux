/**
 * A view as one page that is explored without modux: its image, what each thing in it is, and a small
 * viewer to stand on one of them and follow the lines. One file, which asks the network for nothing.
 */
import { language, t } from '../i18n/index.js';
import type { Scene, SceneEdge, SceneNode } from '../scene.js';
import type { Tour } from '../archi-prototype/walkthrough.js';
import type { PageEdge, PageNode } from './viewer.js';
import viewer from './viewer.js?raw';

export interface PageNames {
  title: string;
  kindOf: (node: SceneNode) => string;
  lineOf: (edge: SceneEdge) => string;
  /** The description of an element, when it has one. */
  textOf: (id: string) => string | undefined;
  /** The walks to follow on it. */
  tours?: Tour[];
}

/** What holds each box: the smallest one around its centre, as the editor itself tells it. */
export function holders(nodes: SceneNode[]): Map<string, string> {
  const found = new Map<string, string>();
  const area = (n: SceneNode) => n.w * n.h;
  for (const n of nodes) {
    const around = nodes.filter((o) => o !== n && area(o) > area(n) && Math.abs(n.x - o.x) < o.w / 2 && Math.abs(n.y - o.y) < o.h / 2);
    const holder = around.sort((a, b) => area(a) - area(b))[0];
    if (holder) found.set(n.id, holder.id);
  }
  return found;
}

const escape = (s: string) => s.replace(/[&<>"]/g, (c) => `&#${c.charCodeAt(0)};`);

const CSS = `*{box-sizing:border-box}
body{margin:0;height:100vh;display:grid;grid-template-columns:320px 1fr;font:14px/1.45 system-ui,sans-serif;color:#172033;background:#fff}
aside{overflow:auto;padding:16px;border-right:1px solid #d5dbe5;background:#f8fafc;overflow-wrap:anywhere}
h1{font-size:18px;margin:0 0 2px}h2{font-size:16px;margin:12px 0 0}h3{font-size:13px;margin:16px 0 4px}
p{margin:4px 0}.made,.kind,small{color:#5b6678}.made{font-size:12px}.text{white-space:pre-wrap;margin:10px 0}
input,select{width:100%;padding:7px 9px;font:inherit;border:1px solid #c3ccd9;border-radius:6px;background:#fff}
input{margin:12px 0}label{display:block;margin-top:12px}select{margin-top:4px}
ul,ol{margin:0;padding:0;list-style:none}ol{padding-left:22px;list-style:decimal}li{padding:3px 0}
button{font:inherit;color:inherit;cursor:pointer;padding:6px 10px;border:1px solid #c3ccd9;border-radius:6px;background:#fff}
button[aria-pressed=true]{background:#1d4ed8;border-color:#1d4ed8;color:#fff}
.steps{display:flex;gap:6px;margin:12px 0}button:disabled{opacity:.45;cursor:default}
.link{border:0;background:none;padding:0;color:#1d4ed8;text-align:left}.link:hover{text-decoration:underline}
.ways{display:flex;flex-direction:column;gap:6px;margin-top:12px}.ways button{text-align:left}
main{position:relative;min-width:0;overflow:hidden}
main svg{display:block;width:100%;height:100%;cursor:grab;touch-action:none;user-select:none;-webkit-user-select:none}
[data-node]{cursor:pointer}.off{opacity:.12}.chosen{filter:drop-shadow(0 0 3px #1d4ed8) drop-shadow(0 0 1px #1d4ed8)}
nav{position:absolute;right:14px;bottom:14px;display:flex;gap:6px}
@media(max-width:700px){body{grid-template-columns:1fr;grid-template-rows:55vh 45vh}main{order:-1}aside{border:0;border-top:1px solid #d5dbe5}}
@media print{body{display:block;height:auto}aside,nav{display:none}}`;

/** {@code image} is the one of `viewImage` with its ids in it. */
export function viewPage(image: string, scene: Scene, names: PageNames, today = new Date()): string {
  const holds = holders(scene.nodes), drawn = new Set(scene.nodes.map((n) => n.id));
  const nodes: PageNode[] = scene.nodes.map((n) => ({
    id: n.id, name: n.label || names.kindOf(n), kind: names.kindOf(n), text: names.textOf(n.id) || undefined, parent: holds.get(n.id),
  })).sort((a, b) => a.name.localeCompare(b.name));
  const edges: PageEdge[] = scene.edges.filter((e) => drawn.has(e.sourceId) && drawn.has(e.targetId)).map((e) => ({
    id: e.id, from: e.sourceId, to: e.targetId, says: names.lineOf(e),
    ...(e.markerStart || e.markerEnd || e.arrow || e.kind === 'contains' ? {} : { both: true }),
  }));
  const texts = {
    all: t('archi.page.all'), near: t('archi.page.near'), before: t('archi.page.before'), after: t('archi.page.after'),
    to: t('archi.page.to'), lines: t('archi.page.lines'), 'route-after': t('archi.page.routeAfter'),
    'route-before': t('archi.page.routeBefore'), 'route-any': t('archi.page.routeAny'), 'route-none': t('archi.page.routeNone'),
    walks: t('archi.page.walks'), elements: t('archi.page.elements'), step: t('archi.walk.progress', { n: '#', total: '##' }), previous: t('archi.walk.previous'), next: t('archi.walk.next'),
  };
  // a name can say anything, also what closes a script
  const data = JSON.stringify({ texts, nodes, edges, tours: names.tours ?? [] }).replace(/</g, '\\u003c');
  const button = (id: string, sign: string, title: string) => `<button type="button" id="${id}" title="${escape(title)}" aria-label="${escape(title)}">${sign}</button>`;
  const search = escape(t('archi.page.search'));
  return `<!doctype html>
<html lang="${language()}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'">
<title>${escape(names.title)}</title>
<style>${CSS}</style>
</head>
<body>
<aside>
<h1>${escape(names.title)}</h1>
<p class="made">${escape(t('archi.page.made', { date: today.toLocaleDateString(language(), { dateStyle: 'long' }) }))}</p>
<input id="search" type="search" placeholder="${search}" aria-label="${search}">
<section id="side" hidden></section>
<ul id="list"></ul>
</aside>
<main>
${image}<nav>${button('in', '+', t('archi.zoom.in'))}${button('out', '−', t('archi.zoom.out'))}${button('fit', '⤢', t('archi.zoom.fit'))}</nav>
</main>
<script type="application/json" id="modux-view">${data}</${'script'}>
<script type="module">
${viewer}</${'script'}>
</body>
</html>
`;
}
