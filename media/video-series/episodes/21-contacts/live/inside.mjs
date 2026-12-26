// What is inside: a context, the contact it keeps, and the kinds of contact there are.
import { openEditor, save, drop, grow, idOf, nothing, props } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'outside', 'Inside');
  await film.play(0.3);
  await drop(film, hand, 'Context', 'Contacts', -230, -120);
  await grow(film, hand, await idOf(page, 'Contacts', 'Context'), 120, 70);
  await drop(film, hand, 'Aggregate', 'Contact', -2, -72);
  await drop(film, hand, 'Enumeration', 'ContactType', 320, -170);
  for (const v of ['NEIGHBOUR', 'SUPPLIER', 'COUNCIL']) {
    await hand.fill(props(page).getByPlaceholder('New value'), v, { move: 0.3 });
    await hand.press('Enter', 0.3);
  }
  await nothing(film, page);
  await film.play(1.2);
  await save(film, page, 'inside');
}
