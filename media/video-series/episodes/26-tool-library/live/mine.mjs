// What a member sees: her own loan.
import { library, start, sql } from './library.mjs';
export default async function (stage) {
  start({ lent: true }); sql("update tool_entity set col_status = 'LENT' where id = 4; insert into loan_entity (id, col_tool_id, col_member_id, col_username, col_lent_on, col_due_on, col_status) values (110, '4', '2', 'member', current_date, current_date + 7, 'OPEN')");
  const { film, hand } = stage, l = library(stage);
  await l.signIn('member', 'MODUX_USER_MEMBER_PASSWORD');
  await hand.click(l.menu('Loans'), { move: 0.6 }); await film.settle(() => l.cell('T4').isVisible(), { after: 2 });
}
