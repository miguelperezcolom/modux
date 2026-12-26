// The rule no field can keep alone, and what it says when it is broken.
import { openEditor, save, props, row } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'fields', 'Inside');
  await hand.click(row(page, 'Contact', 'Aggregate'), { move: 0.5 });
  const add = props(page).locator('#new-invariant');
  await add.scrollIntoViewIfNeeded();
  await film.play(0.4);
  await hand.fill(add, 'Phone or email', { move: 0.5 });
  await hand.press('Enter', 0.5);
  const rule = props(page).locator('[data-invariant="Phone or email"] input');
  await rule.nth(1).scrollIntoViewIfNeeded();
  await hand.fill(rule.nth(0), 'phone is not empty or email is not empty', { move: 0.5 });
  await hand.press('Enter', 0.5);
  await hand.fill(rule.nth(1), 'A contact needs a phone or an e-mail', { move: 0.4 });
  await hand.press('Enter', 1.2);
  await save(film, page, 'rule');
}
