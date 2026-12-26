// What resolves each requirement: here, all of them, the contact and its rules.
import { openEditor, save, put, row } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'screen', 'Inside');
  for (const r of ['Add, change', 'A name, and', 'No badly', 'Search by', 'No two']) {
    await hand.click(row(page, r, 'Requirement'), { move: 0.3 });
    await film.play(0.15);
    await put(film, hand, '+ something that resolves it…', 'Contact (Aggregate)');
  }
  await film.play(0.9);
  await save(film, page, 'trace');
}
