// From the outside in: the system, who uses it, and the one service it is made of.
import { openEditor, save, drop, grow, idOf, connect, nothing } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'analysis', 'From the outside');
  await film.play(0.3);
  await drop(film, hand, 'System', 'Contact book', 60, -60);
  await grow(film, hand, await idOf(page, 'Contact book', 'System'), 190, 150);
  await drop(film, hand, 'Business role', 'Neighbour', -330, 0);
  await drop(film, hand, 'Service (deployment)', 'Contacts', 155, 25);
  await connect(film, hand, await idOf(page, 'Neighbour', 'Business role'), await idOf(page, 'Contacts', 'Service'));
  await nothing(film, page);
  await film.play(1.2);
  await save(film, page, 'outside');
}
