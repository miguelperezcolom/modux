// The screen: an app that lists and edits contacts.
import { openEditor, save, drop, idOf, connect, nothing } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'rule', 'Inside');
  await film.play(0.3);
  await drop(film, hand, 'UI app', 'Contacts', 270, 110);
  await connect(film, hand, await idOf(page, 'Contacts', 'UI app'), await idOf(page, 'Contact', 'Aggregate'));
  await film.play(0.7);
  const menu = page.locator('archi-shell .menu .mi', { hasText: /lists and e/ }).first();
  if (await menu.count()) await hand.click(menu, { move: 0.5 });
  await nothing(film, page);
  await film.play(1.2);
  await save(film, page, 'screen');
}
