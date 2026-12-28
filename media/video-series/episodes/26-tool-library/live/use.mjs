// Lent once, refused twice, and it says why.
import { library, start } from './library.mjs';
export default async function (stage) {
  start(); const { film } = stage, l = library(stage);
  await l.signIn('manager', 'MODUX_USER_MANAGER_PASSWORD');
  await film.play(0.4);
  await l.lend('T1', '1'); await l.says(/Lend tool: done/, 1);
  await stage.hand.click(l.menu('Loans'), { move: 0.4 }); await film.settle(() => l.cell('T1').isVisible(), { after: 1.6 });
  await l.lend('T1', '2'); await l.says(/the tool is lent/);
  await l.lend('T4', '1'); await l.says(/already has 3 tools/);
}
