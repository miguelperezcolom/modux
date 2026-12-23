// What an expression is worth in the page of the editor (a promise, once it is kept).
import { editorPage } from './devtools.mjs';

const ws = await editorPage();
ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { expression: process.argv[2], returnByValue: true, awaitPromise: true } }));
const { result } = JSON.parse((await new Promise((ok) => { ws.onmessage = ok; })).data);
console.log(result.exceptionDetails ? `error: ${JSON.stringify(result.exceptionDetails)}` : result.result.value);
ws.close();
