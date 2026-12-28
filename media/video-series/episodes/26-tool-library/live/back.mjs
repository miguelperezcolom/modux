// It comes back broken, and stays so.
import { library, start } from './library.mjs';
export default async function (stage) {
  start({ lent: true }); const { film, hand, page } = stage, l = library(stage);
  await l.signIn('manager', 'MODUX_USER_MANAGER_PASSWORD');
  await hand.click(l.menu('Return'), { move: 0.3 }); await film.settle(() => page.locator('#loanId').first().isVisible(), { after: 0.2 });
  await l.pick('loanId', 'T1');
  await hand.click(page.locator('vaadin-checkbox#broken').first(), { move: 0.4 });
  await hand.fill(page.locator('#note input, input#note').first(), 'The cable is cut', { move: 0.3 });
  await hand.click(l.button(/^return tool/i), { move: 0.4 }); await l.says(/Return tool: done/, 0.8);
  await hand.click(l.menu('Tools'), { move: 0.4 }); await film.settle(() => l.cell('The cable is cut').isVisible(), { after: 1.6 });
}
