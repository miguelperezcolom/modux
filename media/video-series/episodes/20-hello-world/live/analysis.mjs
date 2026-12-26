// What is asked for: a functional analysis, two requirements, one use case nobody has designed yet.
import { openEditor, save, choose, rename, put, props } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page);
  await film.play(0.8);
  await choose(film, hand, page.locator('select.newany'), 'functionalAnalyses');
  await rename(film, hand, 'Hello world');
  await put(film, hand, '+ new requirement: what it asks for', 'A person writes their name and is greeted');
  await put(film, hand, '+ new requirement: what it asks for', 'Without a name there is no greeting');
  await put(film, hand, '+ new use case: its name', 'Greet');
  await hand.moveTo(props(page).getByText('not designed yet').first(), 0.6);
  await film.play(1.4);
  await save(film, page, 'analysis');
}
