// The page of the editor, over the debugging port of the container (published on this machine only, which is why it is
// spoken to in the clear).
import { get } from 'node:http';

const [host, port] = ['127.0.0.1', 9333];

export async function editorPage() {
  const pages = await new Promise((ok, no) => get({ host, port, path: '/json' }, async (response) => {
    let text = '';
    for await (const chunk of response) text += chunk;
    ok(JSON.parse(text));
  }).on('error', no));
  const address = new URL(pages.find((p) => p.type === 'page').webSocketDebuggerUrl);
  address.host = `${host}:${port}`;
  const ws = new WebSocket(address);
  await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no; });
  return ws;
}
