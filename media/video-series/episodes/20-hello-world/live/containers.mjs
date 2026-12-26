// One level in: what the system is made of.
import { openEditor, save, drop, place, grow, idOf, connect, nothing } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'context', 'Level 2: containers');
  await film.play(0.3);
  await place(film, hand, 'Hello world', 'System', 60, -60);
  const system = await idOf(page, 'Hello world', 'System');
  await grow(film, hand, system, 190, 150);
  await place(film, hand, 'Person', 'Business role', -330, 0);
  await drop(film, hand, 'Service (deployment)', 'Greetings', 155, 25);
  await connect(film, hand, await idOf(page, 'Person', 'Business role'), await idOf(page, 'Greetings', 'Service'));
  await nothing(film, page);
  await film.play(1.4);
  await save(film, page, 'containers');
}
