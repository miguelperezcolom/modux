// A person at the IDE of run.sh: the mouse and the keyboard of its virtual screen, a camera, and eyes on the
// editor's page (DevTools), which says where each thing is. Nothing is done through DevTools: it only looks.
import { execFile, spawn } from 'node:child_process';
import { promisify } from 'node:util';

const run = promisify(execFile), NAME = 'modux-ide-film', PORT = process.env.PORT ?? 9333;
export const wait = (s) => new Promise((ok) => setTimeout(ok, s * 1000));
export const x = async (...args) => (await run('docker', ['exec', '-e', 'DISPLAY=:99', NAME, ...args], { maxBuffer: 1e8 })).stdout;
export const shot = (file) => x('import', '-window', 'root', `/work/${file}.png`);

let at = { x: 960, y: 560 };
/** A gesture is one command, so that it runs smoothly: xdotool waits between its steps by itself. */
const path = (to, seconds) => {
  const n = Math.max(2, Math.round(seconds * 60)), from = at, out = [];
  for (let i = 1; i <= n; i++) {
    const t = i / n, e = t < 0.5 ? 4 * t ** 3 : 1 - (-2 * t + 2) ** 3 / 2;
    out.push('mousemove', String(Math.round(from.x + (to.x - from.x) * e)), String(Math.round(from.y + (to.y - from.y) * e)), 'sleep', '0.0145');
  }
  at = { x: to.x, y: to.y };
  return out;
};
export const move = (to, seconds = 0.6) => x('xdotool', ...path(to, seconds));
export const click = (to, { seconds = 0.6, button = 1, times = 1 } = {}) =>
  x('xdotool', ...path(to, seconds), 'sleep', '0.12', ...Array.from({ length: times }, () => ['click', String(button), 'sleep', '0.06']).flat());
export async function drag(from, to, { seconds = 1, hold = 0.2 } = {}) {
  await x('xdotool', ...path(from, 0.55), 'sleep', '0.1', 'mousedown', '1', 'sleep', '0.1', ...path(to, seconds), 'sleep', String(hold), 'mouseup', '1');
}
export const type = (text, delay = 55) => x('xdotool', 'type', '--delay', String(delay), '--', text);
export const key = (...keys) => x('xdotool', 'key', '--delay', '60', ...keys);

/** Films the screen until `stop()`, into <work>/clips/<name>.mkv. */
export async function camera(name) {
  const p = spawn('docker', ['exec', '-i', NAME, 'ffmpeg', '-y', '-loglevel', 'error', '-f', 'x11grab', '-draw_mouse', '1', '-framerate', '30', '-video_size', '1920x1080',
    '-i', ':99', '-c:v', 'libx264', '-preset', 'ultrafast', '-crf', '12', '-pix_fmt', 'yuv420p', `/work/clips/${name}.mkv`], { stdio: ['pipe', 'inherit', 'inherit'] });
  await wait(0.7);
  return { stop: () => new Promise((ok) => { p.on('close', ok); p.stdin.write('q'); }) };
}

/** The page of the view that is open in the tab in front. */
export async function editor(view) {
  for (let i = 0; i < 60; i++) {
    const pages = await fetch(`http://127.0.0.1:${PORT}/json`).then((r) => r.json()).catch(() => []);
    for (const p of pages.filter((q) => q.type === 'page')) {
      const e = await attach(p).catch(() => null);
      if (e && String(await e.js(`return window.moduxBridge ? moduxBridge({ op: 'viewFile' }) : ''`).catch(() => '')).endsWith(`${view}.modux-view.yaml`)
        && await e.js(`return all('archi-shell .palette, .palette').length > 0`)) return e;
      e?.close();
    }
    await wait(0.5);
  }
  throw new Error(`no editor has the view ${view}`);
}
async function attach(p) {
  const url = new URL(p.webSocketDebuggerUrl); url.host = `127.0.0.1:${PORT}`;
  const ws = new WebSocket(url), open = new Map(); let id = 0;
  await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no; });
  ws.onmessage = (m) => { const d = JSON.parse(m.data); open.get(d.id)?.(d); open.delete(d.id); };
  const js = async (body) => {
    const expression = `(() => { const all = (sel, root = document) => [...root.querySelectorAll(sel), ...(root.host && sel.startsWith(root.host.localName + ' ') ? root.querySelectorAll(sel.slice(root.host.localName.length + 1)) : []), ...[...root.querySelectorAll('*')].flatMap((e) => (e.shadowRoot ? all(sel, e.shadowRoot) : []))];
      const box = (e) => { e.scrollIntoViewIfNeeded?.(true); const b = e.getBoundingClientRect(); return { l: b.x, t: b.y, w: b.width, h: b.height }; }; ${body} })()`;
    const { result: r } = await new Promise((ok, no) => { const i = ++id; open.set(i, ok); setTimeout(() => no(new Error('the page does not answer')), 6000);
      ws.send(JSON.stringify({ id: i, method: 'Runtime.evaluate', params: { expression, returnByValue: true, awaitPromise: true } })); });
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? JSON.stringify(r.exceptionDetails));
    return r.result.value;
  };
  let origin;
  const e = {
    js, close: () => ws.close(),
    /** Where the page is on the screen: the mouse goes to a known point, and the page tells where it saw it. */
    async calibrate() {
      await js(`window.addEventListener('mousemove', (e) => { window.__seen = [e.clientX, e.clientY]; }, true); window.__seen = null; return 1`);
      const back = at, seenAt = async (px, py) => {
        for (let i = 0; i < 20; i++) {
          await js('window.__seen = null; return 1');
          await x('xdotool', 'mousemove', String(px - 1), String(py), 'sleep', '0.05', 'mousemove', String(px), String(py)); await wait(0.2);
          const seen = await js('return window.__seen');
          if (seen) return seen;
        }
      };
      const [p, q] = [await seenAt(900, 400), await seenAt(1300, 700)], k = p && q && 400 / (q[0] - p[0]);
      if (k) origin = { x: 900 - p[0] * k, y: 400 - p[1] * k, k };
      await x('xdotool', 'mousemove', String(back.x), String(back.y));
      if (!origin) throw new Error('the page does not see the mouse');
    },
    /** A point of the page, on the screen. */
    on: (x, y) => ({ x: Math.round(origin.x + x * origin.k), y: Math.round(origin.y + y * origin.k) }),
    /** Finds something: `sel` a selector through shadow roots, `test` a condition on `e`. `fx, fy`: where in it. */
    async find(sel, test = 'true', { fx = 0.5, fy = 0.5, dy } = {}) {
      for (let i = 0; i < 30; i++) {
        const b = await js(`const e = all(${JSON.stringify(sel)}).find((e) => (${test}) && e.getBoundingClientRect().width); return e ? box(e) : null`);
        if (b) return Object.assign(e.on(b.l + b.w * fx, dy === undefined ? b.t + b.h * fy : b.t + dy), { box: b });
        await wait(0.15);
      }
      throw new Error(`not on the page: ${sel} where ${test}`);
    },
    async until(body, what = body) { for (let i = 0; i < 60; i++) { if (await js(`return ${body}`)) return; await wait(0.15); } throw new Error(`it did not happen: ${what}`); },
  };
  return e;
}
