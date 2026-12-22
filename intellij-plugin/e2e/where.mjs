// Where the box of an element is on the screen. The page is drawn off-screen and does not know where it is, so the
// mouse goes to a known point of the screen and the page tells where it saw it.
import { execFileSync } from 'node:child_process';
const [id, container] = process.argv.slice(2);
// The debugging port of the container, on this machine only: it speaks no TLS.
// nosemgrep: typescript.react.security.react-insecure-request.react-insecure-request
const page = (await (await fetch('http://127.0.0.1:9333/json')).json()).find((p) => p.type === 'page');
const ws = new WebSocket(page.webSocketDebuggerUrl.replace(/ws:\/\/[^/]+/, 'ws://127.0.0.1:9333'));
await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no; });
const run = async (expression) => {
  ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { expression, returnByValue: true } }));
  const { result } = JSON.parse((await new Promise((ok) => { ws.onmessage = ok; })).data);
  if (result.exceptionDetails) throw new Error(JSON.stringify(result.exceptionDetails));
  return result.result.value;
};
const mouse = (x, y) => execFileSync('docker', ['exec', '-e', 'DISPLAY=:99', container, 'xdotool', 'mousemove', x, y]);
await run(`addEventListener('mousemove', (e) => { window.seen = [e.clientX, e.clientY]; }, true); 1`);
mouse(1000, 400); mouse(1010, 410);
await new Promise((ok) => setTimeout(ok, 1000));
const seen = await run('window.seen');
const box = await run(`(() => {
  const find = (root) => root.querySelector('g[data-node-id="${id}"]')
    ?? [...root.querySelectorAll('*')].map((e) => e.shadowRoot && find(e.shadowRoot)).find(Boolean);
  const b = find(document).getBoundingClientRect();
  return [b.x + b.width / 2, b.y + b.height * 0.7];
})()`);
console.log(Math.round(1010 - seen[0] + box[0]), Math.round(410 - seen[1] + box[1]));
ws.close();
