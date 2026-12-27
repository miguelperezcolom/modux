// What a contact has, and the validations of each field.
import { openEditor, save, choose, props, row } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'inside', 'Inside');
  const type = await row(page, 'ContactType', 'Enumeration').getAttribute('data-id');
  await hand.click(row(page, 'Contact', 'Aggregate'), { move: 0.5 });
  for (const name of ['name', 'phone', 'email', 'type']) {
    await hand.click(props(page).getByRole('button', { name: '+ field' }), { move: 0.35 });
    const line = props(page).locator('.fieldrow').last();
    await hand.click(line.locator('input').first(), { move: 0.25 });
    await page.keyboard.press('ControlOrMeta+a');
    await hand.type(name);
    await hand.press('Enter', 0.25);
    if (name === 'type') await choose(film, hand, line.locator('select').first(), `enum:${type}`);
    if (name === 'name') await hand.click(line.getByLabel('Mandatory'), { move: 0.4 });
    if (name === 'email') {
      await choose(film, hand, line.getByTitle('+ rule'), 'Email');
      await hand.click(line.getByLabel('Not repeated'), { move: 0.4 });
    }
    await film.play(0.3);
  }
  await film.play(1);
  await save(film, page, 'fields');
}
