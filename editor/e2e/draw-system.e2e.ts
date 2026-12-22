/**
 * A whole system drawn from nothing: boxes from the palette, lines between them, and the panel for the rest. The system is an existing one
 * (`sample/biblioteca`), so at the end there is something to compare with: every element, every
 * field and every reference must be the same. The result is left in `e2e/.out/<system>`.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, SAMPLES, readSystem } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

const LIBRARY = readSystem(join(SAMPLES, 'biblioteca/.modux'));

it('the library, drawn: boxes from the palette and lines between them; the panel for the rest', async () => {
  const editor = await browsing.open({ width: 2400, height: 1500 });
  try {
    // loans, with what they are made of
    const loans = await editor.drop('Context', 'Prestamos', -560, -330);
    await editor.zoomOut(3);
    await editor.grow(loans, 760, 520);
    const book = await editor.drop('Aggregate', 'Libro', -330, -230, loans);
    const member = await editor.drop('Aggregate', 'Socio', -130, -230, loans);
    const loan = await editor.drop('Aggregate', 'Prestamo', 70, -230, loans);
    const lend = await editor.drop('Use case', 'PrestarLibro', -330, 60, loans);
    const giveBack = await editor.drop('Use case', 'DevolverLibro', -130, 60, loans);
    const detect = await editor.drop('Use case', 'DetectarRetrasos', 70, 60, loans);
    const returned = await editor.drop('Event', 'LibroDevuelto', -130, 230, loans);
    const late = await editor.drop('Event', 'PrestamoRetrasado', 270, 60, loans);
    const daily = await editor.drop('Scheduler', 'DiarioRetrasos', 70, 230, loans);
    // notices, apart
    const notices = await editor.drop('Context', 'Avisos', 900, -80, loans);
    await editor.grow(notices, 120, 260);
    const notice = await editor.drop('Aggregate', 'Aviso', 0, -100, notices);
    const register = await editor.drop('Use case', 'RegistrarAviso', 0, 80, notices);
    // who uses it, and where it runs
    const desk = await editor.drop('External system', 'Mostrador', -300, 480, loans);
    const app = await editor.drop('UI app', 'Mostrador', 0, 480, loans);
    const library = await editor.drop('Service (deployment)', 'Biblioteca', 380, 480, loans);
    const noticesService = await editor.drop('Service (deployment)', 'Avisos', 760, 480, loans);

    await editor.connect(daily, detect);
    await editor.connect(detect, late);
    await editor.connect(giveBack, returned);
    await editor.connect(late, register);
    for (const aggregate of [book, member, loan]) await editor.connect(desk, aggregate);
    await editor.connect(app, lend, /^Mostrador fires/);
    await editor.connect(app, giveBack, /^Mostrador fires/);
    // the menu of the desk also keeps the lists
    await editor.connect(app, book, /lists and edits/);
    await editor.connect(app, member, /lists and edits/);
    await editor.connect(app, loan, /lists and edits/);
    // the data: what each one is asked and answers, and the values a field can take
    const models: Record<string, string> = {};
    for (const [i, name] of ['PrestarLibroCommand', 'PrestamoCreado', 'DevolverLibroCommand', 'LibroDevueltoResult'].entries())
      void [i, name];
    // what each aggregate protects
    await editor.drop('Invariant', 'IsbnObligatorio', 0, 0, book);
    await editor.drop('Invariant', 'CarnetObligatorio', 0, 0, member);
    void [notice, library, noticesService, models];

    const drawn = await editor.system();
    console.log(Object.entries(drawn).map(([type, list]) => `${type} ${list.length}`).join(', '));
    await editor.leave('library-drawn');
    await editor.complete(LIBRARY);
    console.log(`written in the panel: ${editor.written.length}`);
    // what the drawing does not give yet: pieces and lines, not texts
    writeFileSync(join(import.meta.dirname, '.out/library-drawn.in-the-panel.json'), JSON.stringify(editor.structure(), null, 1));
    expect(await editor.expectSame(LIBRARY)).toEqual([]);
  } finally { await editor.leave('library-drawn'); }
});
