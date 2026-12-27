// The outermost level: the system, and who uses it.
import { openEditor, save, drop, person, idOf, connect, nothing } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'analysis', 'Level 1: context');
  await film.play(0.3);
  await drop(film, hand, 'System', 'Hello world', 170, 0);
  await person(film, hand, 'Person', -300, 0);
  await connect(film, hand, await idOf(page, 'Person', 'Actor'), await idOf(page, 'Hello world', 'System'));
  await nothing(film, page);
  await film.play(1.4);
  await save(film, page, 'context');
}
