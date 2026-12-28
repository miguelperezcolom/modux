// The deployed system, tried as its page of text says. Its people and tools are put in off camera.
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
const HOME = process.env.TOOLS ?? 'http://localhost:18760/', DB = process.env.TOOLS_DB ?? 'en-tools-postgres-1';
const secrets = () => Object.fromEntries(readFileSync(process.env.TOOLS_ENV, 'utf8').split('\n').filter((l) => /^[A-Z_]+=/.test(l)).map((l) => [l.slice(0, l.indexOf('=')), l.slice(l.indexOf('=') + 1)]));
/** Only the tables of this system, in its own container. */
export const sql = (text) => execFileSync('docker', ['exec', DB, 'psql', '-q', '-v', 'ON_ERROR_STOP=1', '-U', 'user_app', '-d', 'lending', '-c', text]);
export function start({ lent = false } = {}) {
  const people = [['1', 'Luis', 'luis'], ['2', 'Marta', 'member'], ['3', 'Pepe', 'pepe']], tools = [['Drill', 'DRILL'], ['Saw', 'SAW'], ['Ladder', 'LADDER'], ['Sander', 'SANDER']];
  sql(`truncate member_entity, tool_entity, loan_entity, category_entity restart identity cascade;
    ${people.map(([n, name, user], i) => `insert into member_entity (id, col_number, col_name, col_email, col_username, col_up_to_date, col_tools_out) values (${i + 1}, '${n}', '${name}', '${user}@example.com', '${user}', true, ${i ? 'null' : lent ? 3 : 2});`).join('')}
    ${tools.map(([name], i) => `insert into tool_entity (id, col_code, col_name, col_status) values (${i + 1}, 'T${i + 1}', '${name}', '${i === 1 || i === 2 || lent && !i ? 'LENT' : 'AVAILABLE'}');`).join('')}
    ${[2, 3, ...(lent ? [1] : [])].map((t, i) => `insert into loan_entity (id, col_tool_id, col_member_id, col_username, col_lent_on, col_due_on, col_status) values (${100 + i}, '${t}', '1', 'luis', current_date, current_date + 7, 'OPEN');`).join('')}`);
}
export function library({ film, hand, page }) {
  const button = (name) => page.getByRole('button', { name }).first();
  const menu = (name) => page.getByText(name, { exact: true }).first();
  const pick = async (id, words) => {
    await hand.click(page.locator(`#${id}`).first(), { move: 0.4 });
    const item = page.locator('vaadin-combo-box-item:visible, vaadin-select-item:visible', { hasText: words }).first();
    await film.settle(() => item.isVisible(), { after: 0.3 });
    await hand.click(item, { move: 0.35 });
  };
  const cell = (words) => page.locator('vaadin-grid-cell-content', { hasText: words }).first();
  const says = (words, after = 1.8) => film.settle(async () => (await page.getByText(words).count()) > 0, { after });
  return {
    button, menu, pick, cell, says,
    async signIn(user, key) {
      await page.goto(HOME);
      await film.wait(() => page.locator('input[type=password]').isVisible());
      await page.locator('input[name=username]').fill(user); await page.locator('input[type=password]').fill(secrets()[key]); await page.keyboard.press('Enter');
      await film.wait(() => menu('Loans').isVisible()); await film.idle(1.5);
    },
    async lend(tool, member) {
      await hand.click(menu('Lend'), { move: 0.4 });
      await film.settle(() => page.locator('#toolId').first().isVisible(), { after: 0.3 });
      await pick('toolId', tool); await pick('memberId', member);
      await hand.click(button(/^lend tool/i), { move: 0.4 });
    },
  };
}
