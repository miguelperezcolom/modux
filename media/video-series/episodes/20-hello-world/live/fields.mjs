// What goes in (a name, mandatory) and what comes out (a greeting).
import { openEditor, save, props, row } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'design', 'Level 3: inside');
  const field = async (side, name) => {
    await hand.click(row(page, 'Greet', 'Use case'), { move: 0.5 });
    await film.play(0.3);
    await hand.click(props(page).locator('.colorrow button').nth(side), { move: 0.5 });
    await film.play(0.3);
    await hand.click(props(page).getByRole('button', { name: '+ field' }), { move: 0.4 });
    await film.play(0.2);
    const line = props(page).locator('.fieldrow').first();
    await hand.click(line.locator('input').first(), { move: 0.3 });
    await page.keyboard.press('ControlOrMeta+a');
    await hand.type(name);
    await hand.press('Enter', 0.3);
    return line;
  };
  const name = await field(0, 'name');
  await hand.click(name.locator('.flags input').first(), { move: 0.5 });
  await film.play(1.2);
  await field(1, 'greeting');
  await film.play(1);
  await save(film, page, 'fields');
}
