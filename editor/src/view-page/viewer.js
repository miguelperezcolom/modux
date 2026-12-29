/**
 * What runs inside an exported view: a page of its own, in a browser that may never have seen modux. It
 * goes into the page as it is written here, so it imports nothing and asks nobody for anything.
 */

/** Every element drawn inside that one, itself included. */
export function inside(nodes, id) {
  const found = new Set([id]);
  for (const at of found) for (const n of nodes) if (n.parent === at) found.add(n.id);
  return found;
}

function steps(edges, way) {
  const from = new Map();
  const add = (a, b, edge) => { if (!from.has(a)) from.set(a, []); from.get(a).push({ to: b, edge: edge.id }); };
  for (const e of edges) {
    if (way !== 'before' || e.both) add(e.from, e.to, e);
    if (way !== 'after' || e.both) add(e.to, e.from, e);
  }
  return from;
}

/**
 * Everything the lines lead to from an element and from what it holds: along the arrows ('after'), against
 * them ('before'), or one line away in any direction ('near'). A line without an arrow is followed both ways.
 */
export function follow({ nodes, edges }, id, way) {
  const start = inside(nodes, id), found = new Set(start), lines = new Set();
  const from = steps(edges, way);
  for (const at of way === 'near' ? start : found) for (const { to, edge } of from.get(at) ?? []) { lines.add(edge); found.add(to); }
  return { nodes: found, edges: lines };
}

function shortest({ nodes, edges }, a, b, way) {
  const start = inside(nodes, a), end = inside(nodes, b), from = steps(edges, way);
  const came = new Map([...start].map((id) => [id, null]));
  for (const at of came.keys()) {
    if (end.has(at)) {
      const path = { nodes: [at], edges: [] };
      for (let step = came.get(at); step; step = came.get(step.at)) { path.nodes.unshift(step.at); path.edges.unshift(step.edge); }
      return path;
    }
    for (const { to, edge } of from.get(at) ?? []) if (!came.has(to)) came.set(to, { at, edge });
  }
  return null;
}

/** The shortest way between two elements: along the arrows, else against them, else through any line. */
export function route(view, a, b) {
  for (const way of ['after', 'before', 'any']) {
    const path = shortest(view, a, b, way);
    if (path) return { ...path, way };
  }
  return null;
}

function start() {
  const view = JSON.parse(document.getElementById('modux-view').textContent);
  const { texts } = view, byId = new Map(view.nodes.map((n) => [n.id, n]));
  const svg = document.querySelector('main svg'), side = document.getElementById('side'), list = document.getElementById('list');
  const search = document.getElementById('search');
  let chosen = null, way = 'near', target = '', walk = null; // walk: which one and at what stop

  const make = (tag, props = {}, ...children) => {
    const el = Object.assign(document.createElement(tag), props);
    el.append(...children);
    return el;
  };
  const link = (id) => make('button', { type: 'button', className: 'link', textContent: byId.get(id).name, onclick: () => choose(id) });
  /** With its kind: an aggregate, its context and its service may have one name. */
  const told = (id) => [link(id), make('small', { textContent: ` ${byId.get(id).kind}` })];

  function light(lit) {
    const holding = new Set();
    // what holds something lit stays too: without its box nobody knows where that is
    if (lit) for (const id of lit.nodes) for (let n = byId.get(id); n; n = byId.get(n.parent)) holding.add(n.id);
    for (const g of svg.querySelectorAll('[data-node]')) {
      g.classList.toggle('off', !!lit && !holding.has(g.dataset.node));
      g.classList.toggle('chosen', g.dataset.node === chosen);
    }
    const lines = new Set(lit?.edges);
    for (const g of svg.querySelectorAll('[data-edge]')) g.classList.toggle('off', !!lit && !lines.has(g.dataset.edge));
  }

  function choose(id) {
    walk = null;
    chosen = id;
    target = '';
    show();
  }

  const walker = (tour, textContent) => make('button', { type: 'button', textContent, onclick: () => go(tour, 0) });

  function go(tour, at) {
    if (!tour.stops[at]) return;
    const pressed = document.activeElement?.id; // the buttons are drawn again: the keyboard stays where it was
    walk = { tour, at };
    chosen = null;
    show();
    if (pressed) document.getElementById(pressed)?.focus();
  }

  function showStop({ tour, at }) {
    const stop = tour.stops[at], ids = new Set(stop.shows), move = (id, to, textContent) => make('button', { type: 'button', id, textContent, disabled: !tour.stops[to], onclick: () => go(tour, to) });
    light({ nodes: ids, edges: view.edges.filter((e) => ids.has(e.from) && ids.has(e.to)).map((e) => e.id) });
    side.hidden = false;
    list.hidden = !search.value;
    side.replaceChildren(
      make('button', { type: 'button', id: 'all', textContent: texts.all, onclick: () => choose(null) }),
      make('h2', { textContent: tour.name }),
      make('div', { className: 'steps' }, move('previous', at - 1, `← ${texts.previous}`), move('next', at + 1, `${texts.next} →`)),
      make('p', { className: 'kind', textContent: texts.step.replace('##', tour.stops.length).replace('#', at + 1) }),
      make('div', { id: 'stop', role: 'status' }, make('h3', { textContent: stop.name }), ...stop.text.map((s) => make('p', { textContent: s }))),
      make('ul', {}, ...stop.shows.filter((id) => id !== tour.id).map((id) => make('li', {}, ...told(id)))),
    );
  }

  function show() {
    if (walk) return showStop(walk);
    const node = byId.get(chosen), found = node && target ? route(view, chosen, target) : null;
    light(node ? (target ? found ?? { nodes: [chosen, target], edges: [] } : follow(view, chosen, way)) : null);
    list.hidden = !!node && !search.value;
    if (!node) {
      side.hidden = !view.tours.length;
      return side.replaceChildren(make('h3', { textContent: texts.walks }), ...view.tours.map((tour) => walker(tour, `▶ ${tour.name}`)), make('h3', { textContent: texts.elements }));
    }
    side.hidden = false;
    const mine = view.tours.find((tour) => tour.id === chosen);
    const lines = view.edges.filter((e) => e.from === chosen || e.to === chosen);
    const others = view.nodes.filter((n) => n.id !== chosen);
    side.replaceChildren(
      make('button', { type: 'button', id: 'all', textContent: texts.all, onclick: () => choose(null) }),
      make('h2', { textContent: node.name }), make('p', { className: 'kind', textContent: node.kind }),
      ...(node.text ? [make('p', { className: 'text', textContent: node.text })] : []),
      ...(mine ? [walker(mine, `▶ ${texts.walks}`)] : []),
      make('div', { className: 'ways', role: 'group' }, ...['near', 'before', 'after'].map((w) => {
        const b = make('button', { type: 'button', textContent: texts[w], onclick: () => { way = w; target = ''; show(); } });
        b.dataset.way = w;
        b.setAttribute('aria-pressed', String(!target && way === w));
        return b;
      })),
      make('label', {}, texts.to, make('select', { id: 'to', onchange: (e) => { target = e.target.value; show(); } },
        make('option', { value: '', textContent: '—' }),
        ...others.map((n) => make('option', { value: n.id, textContent: `${n.name} · ${n.kind}`, selected: n.id === target })))),
      ...(target ? [make('p', { id: 'route', role: 'status', textContent: found ? texts[`route-${found.way}`] : texts['route-none'] })] : []),
      ...(found ? [make('ol', {}, ...found.nodes.map((id) => make('li', {}, ...told(id))))] : []),
      ...(!target && lines.length ? [make('h3', { textContent: texts.lines }), make('ul', {}, ...lines.map((e) => e.from === chosen
        ? make('li', {}, `${e.both ? '—' : '→'} ${e.says} `, ...told(e.to))
        : make('li', {}, `${e.both ? '—' : '←'} ${e.says} `, ...told(e.from))))] : []),
    );
  }

  function fill() {
    const plain = (s) => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase(), wanted = plain(search.value.trim());
    const shown = view.nodes.filter((n) => plain(`${n.name} ${n.kind}`).includes(wanted));
    list.replaceChildren(...shown.map((n) => make('li', {}, ...told(n.id))));
    list.hidden = !!(chosen || walk) && !search.value;
  }
  search.oninput = fill;

  // moving around: the wheel zooms where it points, dragging moves the paper
  const whole = svg.viewBox.baseVal, box = { x: whole.x, y: whole.y, w: whole.width, h: whole.height }, all = { ...box };
  const look = () => svg.setAttribute('viewBox', `${box.x} ${box.y} ${box.w} ${box.h}`);
  const scale = () => Math.max(box.w / svg.clientWidth, box.h / svg.clientHeight);
  const zoom = (by, cx, cy) => {
    const f = Math.min(Math.max(by, all.w / 40 / box.w), all.w * 4 / box.w);
    box.x = cx - (cx - box.x) * f; box.y = cy - (cy - box.y) * f; box.w *= f; box.h *= f;
    look();
  };
  svg.addEventListener('wheel', (e) => {
    e.preventDefault();
    const p = new DOMPoint(e.clientX, e.clientY).matrixTransform(svg.getScreenCTM().inverse());
    zoom(Math.exp(e.deltaY * (e.deltaMode ? 0.05 : 0.002)), p.x, p.y);
  }, { passive: false });
  let drag = null;
  svg.addEventListener('pointerdown', (e) => { if (!e.button) drag = { x: e.clientX, y: e.clientY, moved: false, on: e.target }; });
  addEventListener('pointermove', (e) => {
    if (!drag) return;
    const dx = e.clientX - drag.x, dy = e.clientY - drag.y;
    if (!drag.moved && Math.hypot(dx, dy) < 4) return;
    const s = scale();
    drag = { ...drag, x: e.clientX, y: e.clientY, moved: true };
    box.x -= dx * s; box.y -= dy * s;
    look();
  });
  addEventListener('pointerup', () => {
    if (drag && !drag.moved) choose(drag.on.closest('[data-node]')?.dataset.node ?? null);
    drag = null;
  });
  addEventListener('pointercancel', () => { drag = null; });
  for (const [id, by] of [['in', 0.8], ['out', 1.25]]) document.getElementById(id).onclick = () => zoom(by, box.x + box.w / 2, box.y + box.h / 2);
  document.getElementById('fit').onclick = () => { Object.assign(box, all); look(); };
  addEventListener('keydown', (e) => {
    const by = { ArrowLeft: -1, ArrowRight: 1 }[e.key];
    if (walk && by && !e.target.matches?.('input, select')) go(walk.tour, walk.at + by);
  });
  addEventListener('keydown', (e) => { if (e.key === 'Escape') { search.value = ''; fill(); choose(null); } });

  fill();
  show();
}

if (globalThis.document?.getElementById('modux-view')) start();
