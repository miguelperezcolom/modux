// The system that capture.sh deployed: no name, then a name.
export default async function ({ film, hand, page }) {
  await page.goto(process.env.HELLO ?? 'http://localhost:8080/');
  const input = page.locator('input').first(), greet = page.getByRole('button', { name: /greet/i }).last();
  await film.wait(async () => (await input.isVisible()) && (await greet.isVisible()));
  await film.idle(1);
  await film.play(1.4);
  await hand.click(greet, { move: 0.7 });
  await film.settle(async () => (await page.getByText('Cannot be empty').count()) > 0, { after: 2 });
  await hand.fill(input, 'Ana', { move: 0.6 });
  await film.play(0.3);
  await hand.click(greet, { move: 0.6 });
  await film.settle(async () => (await page.getByText('Hello, Ana').count()) > 0, { after: 2.8 });
}
