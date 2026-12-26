// Among what the shot before left: by a part of the name, then by type.
export default async function ({ film, hand, page }) {
  await page.goto(process.env.CONTACTS ?? 'http://localhost:8080/');
  const seen = async (text) => page.getByText(text).first().isVisible().catch(() => false);
  await film.wait(() => seen('ana@example.com'));
  await film.idle(1);
  await film.play(0.4);
  await hand.fill(page.getByPlaceholder(/search/i).first(), 'ruiz', { move: 0.5 });
  await hand.press('Enter', 0.2);
  await film.settle(async () => !(await seen('ana@example.com')), { after: 2 });
  // the search is taken off by its cross
  const cross = { x: 157, y: 181 };
  await hand.moveTo(cross, 0.4);
  await page.mouse.click(cross.x, cross.y);
  await film.settle(() => seen('ana@example.com'), { after: 0.5 });
  // and by type: the list of filters opens in the search box
  const filters = page.getByText('Filter by').first();
  if (!await filters.isVisible().catch(() => false)) await hand.click(page.locator('input').first(), { move: 0.4 });
  const kind = page.getByText('Type', { exact: true }).first();
  await hand.click(kind, { move: 0.5 });
  const one = page.getByText('Neighbour', { exact: true }).first();
  await film.settle(() => one.isVisible(), { after: 0.3 });
  await hand.click(one, { move: 0.4 });
  await film.settle(async () => !(await seen('Ruiz Plumbing')), { after: 2 });
}
