// Runs live shots without filming them: to find what fails in seconds, and to leave the state the
// next shots start from (then they can be filmed at the same time).
//   node lib/rehearse.mjs episodes/20-hello-world analysis design …      # one PNG of the end of each, in build/<episode>/stills
import { mkdirSync } from 'node:fs';
import { basename, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { readFileSync } from 'node:fs';
import { open, close, Film, FPS } from './frames.mjs';
import { Hand } from './live.mjs';

const here = resolve(fileURLToPath(import.meta.url), '../..'), epDir = resolve(here, process.argv[2]);
const ep = JSON.parse(readFileSync(join(epDir, 'episode.json'), 'utf8')), stills = join(here, 'build', basename(epDir), 'stills');
mkdirSync(stills, { recursive: true });
class Rehearsal extends Film {
  time = 0;
  async frame() { this.time++; await this.idle(1 / FPS); }
  get seconds() { return this.time / FPS; }
}
for (const id of process.argv.slice(3)) {
  const scene = ep.scenes.find((s) => s.id === id), shot = await open({ scale: scene.scale ?? 1.5 });
  const film = new Rehearsal(shot.page, join(stills, '_discard.mp4'));
  try {
    const mod = await import(pathToFileURL(resolve(epDir, scene.script)).href);
    await mod.default({ film, hand: new Hand(film), page: shot.page, context: shot.context, scene, seconds: 0, epDir });
    console.log(`${id}: ok, ${film.seconds.toFixed(1)}s`);
  } catch (e) { console.log(`${id}: FAILED at ${film.seconds.toFixed(1)}s: ${e.message.slice(0, 500)}`); process.exitCode = 1; }
  await shot.page.screenshot({ path: join(stills, `${id}-end.png`) });
  film.ff.kill();
  await shot.context.close();
  if (process.exitCode) break;
}
await close();
process.exit();   // ffmpeg's pipes would keep it alive
