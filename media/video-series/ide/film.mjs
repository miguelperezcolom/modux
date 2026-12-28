// Films the scenes of an episode in IntelliJ, in order, in the IDE that ide/run.sh started:
//   node ide/film.mjs episodes/20-hello-world [scene,scene…]
//   CUT=1 FASTEST=2.5 node ide/film.mjs episodes/20-hello-world containers     # only cuts again what was filmed (a busy machine films slowly)
// Each is cut to its narration: faster (never slower) when the hands take longer than the voice, and holding the
// last picture when they take less. Then: node lib/episode.mjs <episode> --assemble
import { readFileSync, writeFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { basename, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { camera, shot, wait } from './hand.mjs';

const dir = resolve(process.argv[2]), name = basename(dir), root = resolve(dir, '../..'), work = process.env.WORK ?? resolve(root, 'build', `${name.split('-')[0]}-ide`);
const scenes = (await import(pathToFileURL(`${dir}/ide.mjs`).href)).default, only = process.argv[3]?.split(',') ?? Object.keys(scenes);
const voice = JSON.parse(readFileSync(`${root}/build/${name}/audio/en/timings.json`, 'utf8'));
const FASTEST = Number(process.env.FASTEST ?? 1.7);
async function take(id) {
  const s = scenes[id];
  await s.before?.(); await wait(0.4);
  const cam = await camera(id);
  const from = Date.now(), waits = [];
  // what is only waiting for a machine: it is seen, but quickly
  const fast = async (f) => { const a = (Date.now() - from) / 1000; const r = await f(); waits.push([a, (Date.now() - from) / 1000]); return r; };
  try { await s.film({ fast }); } catch (err) { await shot(`failed-${id}`); await cam.stop(); throw err; }
  const ended = (Date.now() - from) / 1000;
  await cam.stop();
  writeFileSync(`${work}/clips/${id}.json`, JSON.stringify({ ended, waits }));
}
for (const id of only) {
  if (!process.env.CUT) await take(id);
  const { ended, waits } = JSON.parse(readFileSync(`${work}/clips/${id}.json`, 'utf8'));
  const raw = `${work}/clips/${id}.mkv`, has = Number(execFileSync('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', raw]));
  // the camera starts a moment before `from`: the end is the common point
  const began = has - ended, cuts = []; let at = Math.max(0, began - 0.2);
  for (const [a, b] of waits) { cuts.push([at, began + a, 1], [began + a, began + b, Math.max(1, (b - a) / 1.6)]); at = began + b; }
  cuts.push([at, has, 1]);
  const seen = cuts.reduce((sum, [a, b, v]) => sum + (b - a) / v, 0), wants = 0.5 + voice[id].duration + 0.9;
  const speed = Math.min(FASTEST, Math.max(1, seen / wants)), lasts = Math.max(wants, seen / speed);
  const parts = cuts.map(([a, b, v], i) => `[0:v]trim=${a}:${b},setpts=(PTS-STARTPTS)/${v * speed}[p${i}]`).join(';');
  execFileSync('ffmpeg', ['-y', '-loglevel', 'error', '-i', raw, '-filter_complex', `${parts};${cuts.map((_, i) => `[p${i}]`).join('')}concat=n=${cuts.length},fps=30,tpad=stop_mode=clone:stop_duration=30[v]`, '-map', '[v]', '-t', lasts.toFixed(3),
    '-c:v', 'libx264', '-preset', 'medium', '-crf', '14', '-pix_fmt', 'yuv420p', '-profile:v', 'high', `${root}/build/${name}/scenes/${id}.mp4`]);
  console.log(`${id.padEnd(12)} filmed ${has.toFixed(1)}s, voice ${voice[id].duration.toFixed(1)}s, scene ${lasts.toFixed(1)}s at ×${speed.toFixed(2)}`);
}
process.exit();
