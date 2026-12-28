// Does the scenes in the IDE without filming them, and leaves a picture of the end of each: node ide/rehearse.mjs episodes/26-tool-library analysis,workshop
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { shot, wait } from './hand.mjs';
const scenes = (await import(pathToFileURL(`${resolve(process.argv[2])}/ide.mjs`).href)).default;
for (const id of process.argv[3]?.split(',') ?? Object.keys(scenes)) {
  const from = Date.now();
  try { await scenes[id].before?.(); await wait(0.4); await scenes[id].film({ fast: (f) => f() }); await shot(`n-${id}`); console.log('ok  ', id, ((Date.now() - from) / 1000).toFixed(1)); }
  catch (err) { await shot(`failed-${id}`); console.log('FAIL', id, err.message.split('\n')[0]); process.exit(1); }
}
process.exit();
