// The system that capture.sh deployed, tried as its requirements say. It starts empty.
import { execFileSync } from 'node:child_process';
export default async function ({ film, hand, page }) {
  const sql = `do $$ declare t record; begin for t in select schemaname s, tablename n from pg_tables where tablename = 'contact' loop execute format('truncate %I.%I cascade', t.s, t.n); end loop; end $$`;
  execFileSync('docker', ['exec', 'contacts-postgres-1', 'sh', '-c', 'for d in $(psql -U "$POSTGRES_USER" -At -c "select datname from pg_database where not datistemplate"); do psql -U "$POSTGRES_USER" -d $d -c "$0"; done', sql]);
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
  await film.play(1.4);

  await fresh();
  await hand.fill(field('name'), 'Ana', { move: 0.4 });
  await hand.click(saveIt, { move: 0.5 });
  await says('A contact needs a phone or an e-mail');
  await hand.fill(field('email'), 'ana@', { move: 0.4 });
  await hand.click(saveIt, { move: 0.5 });
  await film.play(1.8);
  await hand.fill(field('email'), 'ana@example.com', { move: 0.4 });
  await kind('neighbour');
  await hand.click(saveIt, { move: 0.5 });
  await film.play(1.4);

  await list();
  await film.play(0.8);
  const search = page.getByPlaceholder(/search/i).first();
  await hand.fill(search, 'ruiz', { move: 0.5 });
  await hand.press('Enter', 0.2);
  await film.settle(async () => !(await page.getByText('ana@example.com').first().isVisible().catch(() => false)), { after: 1.8 });
}
