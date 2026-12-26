// What is asked for: five requirements.
import { openEditor, save, choose, rename, put } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page);
  await film.play(0.4);
  await choose(film, hand, page.locator('select.newany'), 'functionalAnalyses');
  await rename(film, hand, 'Contact book');
  for (const asked of ['Add, change and delete contacts', 'A name, and a phone or an e-mail', 'No badly written e-mails', 'Search by name, filter by type', 'No two contacts with the same e-mail'])
    await put(film, hand, '+ new requirement: what it asks for', asked);
  await film.play(1.2);
  await save(film, page, 'analysis');
}
