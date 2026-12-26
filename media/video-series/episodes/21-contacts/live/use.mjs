// The system that capture.sh deployed, tried as its requirements say. It starts empty.
import { execFileSync } from 'node:child_process';
export default async function ({ film, hand, page }) {
  // only the table of this system, in its own container
  execFileSync('docker', ['exec', 'contacts-postgres-1', 'sh', '-c', 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d contacts -c "truncate contact_entity"']);
  const HOME = process.env.CONTACTS ?? 'http://localhost:8080/';
  const field = (id) => page.locator(`#${id} input, input#${id}`).first();
  const create = page.getByRole('button', { name: /^new/i }).first(), saveIt = page.getByRole('button', { name: /^(save|create)$/i }).first();
  const says = (text) => film.settle(async () => (await page.getByText(text).count()) > 0, { after: 1.8 });
  const list = async () => { await page.goto(HOME); await film.wait(() => create.isVisible()); await film.idle(1); };
  const fresh = async () => { await list(); await hand.click(create, { move: 0.4 }); await film.settle(() => field('name').isVisible(), { after: 0.3 }); };
  const kind = async (name) => {
    await hand.click(page.locator('vaadin-select#type'), { move: 0.4 });
    const item = page.locator('vaadin-select-item', { hasText: new RegExp(name, 'i') }).last();
    await film.settle(() => item.isVisible(), { after: 0.3 });
    await hand.click(item, { move: 0.3 });
  };

  await list();
  await film.play(0.6);
  await fresh();
  await hand.fill(field('name'), 'Ruiz Plumbing', { move: 0.4 });
  await hand.fill(field('phone'), '971000111', { move: 0.3 });
  await kind('supplier');
  await hand.click(saveIt, { move: 0.5 });
  await says(/saved/i);

  await fresh();
  await hand.fill(field('name'), 'Ana', { move: 0.4 });
  await hand.click(saveIt, { move: 0.5 });
  await says('A contact needs a phone or an e-mail');
  await hand.fill(field('email'), 'ana@', { move: 0.4 });
  await hand.click(saveIt, { move: 0.5 });
  await film.play(1.8);
  await hand.click(field('email'), { move: 0.4 });
  await page.keyboard.press('ControlOrMeta+a');
  await hand.type('ana@example.com');
  await kind('neighbour');
  await hand.click(saveIt, { move: 0.5 });
  await says(/saved/i);
  await list();
  await film.settle(async () => (await page.getByText('ana@example.com').count()) > 0, { after: 1.2 });
}
