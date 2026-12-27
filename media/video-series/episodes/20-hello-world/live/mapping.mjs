// How the greeting is made (a text with the name inside), and the screen.
import { openEditor, save, choose, props, row } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'fields', 'Level 3: inside');
  await hand.click(row(page, 'Greet', 'Use case'), { move: 0.5 });
  await film.play(0.4);
  await hand.click(props(page).getByText('New mapping'), { move: 0.6 });
  await film.play(0.4);
  await choose(film, hand, props(page).getByTitle('What is done to it'), { label: 'text with fields' });
  const text = props(page).locator('[data-target] input');
  await hand.click(text, { move: 0.4 });
  await page.keyboard.press('ControlOrMeta+a');
  await hand.type('Hello, {name}', 0.06);
  await hand.press('Enter', 0.9);
  await hand.click(props(page).locator('[data-expose=ui]'), { move: 0.7 });
  await film.play(1.4);
  await save(film, page, 'mapping');
}
