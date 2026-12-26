// Where it lives and what deploys it: a context, the use case inside, a service.
import { openEditor, save, drop, drag, row, idOf, box, nothing } from './editor.mjs';
export default async function ({ film, hand, page }) {
  await openEditor(film, page, 'analysis');
  await film.play(0.4);
  await drop(film, hand, 'Context', 'Greetings', -300, -120);
  await nothing(film, page);
  const context = await idOf(page, 'Greetings', 'Context'), greet = row(page, 'Greet', 'Use case');
  let c = await box(page, context);
  await greet.scrollIntoViewIfNeeded();
  const g = await greet.boundingBox();
  await drag(film, hand, { x: g.x + 40, y: g.y + g.height / 2 }, { x: c.x + c.width / 2, y: c.y + c.height / 2 + 8 });
  await drop(film, hand, 'Service (deployment)', 'Greetings', 290, -100);
  await film.play(1.2);
  await save(film, page, 'design');
}
