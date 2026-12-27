// And inside the service: a context, with the use case in it.
import { openEditor, save, drop, place, idOf, box, nothing, drag, row } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'containers', 'Level 3: inside');
  await film.play(0.3);
  await drop(film, hand, 'Context', 'Greetings', 0, -40);
  await nothing(film, page);
  const c = await box(page, await idOf(page, 'Greetings', 'Context')), greet = row(page, 'Greet', 'Use case');
  await greet.scrollIntoViewIfNeeded();
  const g = await greet.boundingBox();
  await drag(film, hand, { x: g.x + 40, y: g.y + g.height / 2 }, { x: c.x + c.width / 2, y: c.y + c.height / 2 + 8 });
  await nothing(film, page);
  await film.play(1.4);
  await save(film, page, 'design');
}
