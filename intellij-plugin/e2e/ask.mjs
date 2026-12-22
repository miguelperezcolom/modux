// What an expression is worth in the page of the editor (a promise, once it is kept).
// The debugging port of the container, on this machine only: it speaks no TLS.
// nosemgrep: typescript.react.security.react-insecure-request.react-insecure-request
const page = (await (await fetch('http://127.0.0.1:9333/json')).json()).find((p) => p.type === 'page');
const ws = new WebSocket(page.webSocketDebuggerUrl.replace(/ws:\/\/[^/]+/, 'ws://127.0.0.1:9333'));
await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no; });
ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { expression: process.argv[2], returnByValue: true, awaitPromise: true } }));
const { result } = JSON.parse((await new Promise((ok) => { ws.onmessage = ok; })).data);
console.log(result.exceptionDetails ? `error: ${JSON.stringify(result.exceptionDetails)}` : result.result.value);
ws.close();
