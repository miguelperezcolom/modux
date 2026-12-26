/**
 * A whole system drawn from nothing: boxes from the palette, lines between them, and the panel for the rest. The system is an existing one
 * (`sample/biblioteca`), so at the end there is something to compare with: every element, every
 * field and every reference must be the same. The result is left in `e2e/.out/<system>`.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, SAMPLES, readSystem, type Piece } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

const LIBRARY = readSystem(join(SAMPLES, 'biblioteca/.modux'));

const list = (x: unknown) => (x ?? []) as Piece[];
const named = (type: string, name: string) => LIBRARY[type].find((x) => x.name === name)!;

it('the library, drawn: boxes from the palette and lines between them; the panel for the texts', async () => {
  const editor = await browsing.open({ width: 2400, height: 1500 });
  const form = editor.page.locator('archi-shell .props .form');
  const type = async (selector: string, text: string) => { const at = form.locator(selector); await at.fill(text); await at.blur(); };
  const pick = async (id: string) => { await editor.nothingSelected(); await editor.page.locator(`archi-shell .tree .row[data-id="${id}"]`).click(); };
  try {
    // loans, with what they are made of
    const loans = await editor.drop('Context', 'Prestamos', -560, -330);
    await editor.zoomOut(5);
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
    await editor.drop('Service (deployment)', 'Biblioteca', 380, 480, loans);
    const apart = await editor.drop('Service (deployment)', 'Avisos', 760, 480, loans);

    // the first service took both contexts, and the notices run apart
    const module = (await editor.system()).modules.find((m) => m.boundedContextId === notices)!.id as string;
    await editor.place(module, 'Avisos', 0, 20, apart);
    // what each use case does by itself, before it tells anybody
    for (const [useCase, step] of [[lend, 'prestar'], [giveBack, 'devolver'], [detect, 'detectar'], [register, 'registrar']])
      await editor.drop('Use case step', step, 0, 0, useCase);

    await editor.connect(daily, detect);
    await editor.connect(detect, late);
    await editor.connect(giveBack, returned);
    await editor.connect(late, register);
    for (const used of [book, member, loan, lend, giveBack]) await editor.connect(desk, used);
    await editor.connect(app, lend, /^Mostrador fires/);
    await editor.connect(app, giveBack, /^Mostrador fires/);
    // the menu of the desk also keeps the lists
    await editor.connect(app, book, /lists and edits/);
    await editor.connect(app, member, /lists and edits/);
    await editor.connect(app, loan, /lists and edits/);

    // what each aggregate protects
    for (const [aggregate, name] of [[book, 'Libro'], [member, 'Socio']]) {
      const [rule] = list(named('aggregates', name).invariants), [condition] = list(rule.conditions);
      await editor.drop('Invariant', rule.name as string, 0, 0, aggregate);
      await type('input[placeholder="total >= 0"]', condition.expression as string);
      await form.locator('input').nth(2).fill(condition.errorMessage as string); await form.locator('input').nth(2).blur();
    }

    // the data: the state every aggregate brought with it, and what is asked, answered and told
    const models = new Map<string, string>(), enums = new Map<string, string>();
    const aggregates = (await editor.system()).aggregates;
    for (const [i, [aggregate, name]] of [[book, 'Libro'], [member, 'Socio'], [loan, 'Prestamo'], [notice, 'Aviso']].entries()) {
      const state = aggregates.find((a) => a.id === aggregate)!.modelId as string;
      await editor.place(state, name, -2300 + i * 320, -1150);
      models.set(named('aggregates', name).modelId as string, state);
    }
    for (const [i, model] of LIBRARY.models.filter((m) => !models.has(m.id as string)).entries())
      models.set(model.id as string, await editor.drop('Model', model.name as string, -2300 + (i % 3) * 320, i < 3 ? -350 : 250));
    for (const [i, one] of LIBRARY.enums.entries()) {
      const id = await editor.drop('Enumeration', one.name as string, -900 + i * 320, -1150);
      enums.set(one.id as string, id);
      for (const value of list(one.values)) { const at = form.locator('input[placeholder]').last(); await at.fill(value.name as string); await at.press('Enter'); }
    }
    for (const model of LIBRARY.models) {
      const id = models.get(model.id as string)!;
      for (const field of list(model.fields)) {
        const box = await editor.drop('Field', field.name as string, 0, 0, id);
        if (field.enumId) await editor.connect(box, enums.get(field.enumId as string)!);
      }
      await pick(id);
      for (const [i, field] of list(model.fields).entries()) {
        const row = form.locator('.fieldrow').nth(i);
        if (field.basicType && field.type !== 'string') await row.locator('select').first().selectOption(field.type as string);
        for (const rule of list(field.validations)) if (rule.type === 'NotNull') await row.locator('.flags input').first().check(); else await row.locator('.flags select').last().selectOption(rule.type as string);
      }
    }
    const model = (name: string) => models.get(named('models', name).id as string)!;
    await editor.connect(lend, model('PrestarLibroInput'), /input/);
    await editor.connect(lend, model('PrestamoRegistrado'), /output/);
    await editor.connect(giveBack, model('DevolverLibroInput'), /input/);
    await editor.connect(giveBack, model('LibroDevueltoPayload'), /output/);
    await editor.connect(returned, model('LibroDevueltoPayload'));
    await editor.connect(detect, model('RetrasosDetectados'), /output/);
    await editor.connect(late, model('PrestamoRetrasadoPayload'));
    await editor.connect(register, model('PrestamoRetrasadoPayload'), /input/);
    await editor.picture('library-drawn');

    const drawn = await editor.system();
    console.log(Object.entries(drawn).map(([type, all]) => `${type} ${all.length}`).join(', '));
    await editor.leave('library-drawn');
    // who announces the delay is, as drawn, the use case that finds it out; the sample only says whose data it is
    const wanted = structuredClone(LIBRARY);
    for (const flow of wanted.flows) { delete flow.triggerAggregateId; flow.triggerUseCaseId = named('useCases', 'DetectarRetrasos').id; }
    await editor.complete(wanted);
    console.log(`written in the panel: ${editor.written.length}`);
    // what the drawing does not give yet: pieces and lines, not texts
    writeFileSync(join(import.meta.dirname, '.out/library-drawn.in-the-panel.json'), JSON.stringify(editor.structure(), null, 1));
    writeFileSync(join(import.meta.dirname, '.out/library-drawn.written.json'), JSON.stringify(editor.written, null, 1));
    // the project is not something to draw, a step written in words already tells what the drawn line says,
    // and what the code of a custom step reads, changes and publishes is chosen in its panel
    expect(editor.structure()).toEqual({ '+ projects': 1, '- UseCaseStepEntity': 1, '→ ProjectEntity.serviceIds': 2,
      '→ UseCaseStepEntity.changesAggregateIds': 6, '→ UseCaseStepEntity.publishesEventIds': 1, '→ UseCaseStepEntity.readsIds': 1 });
    expect(await editor.expectSame(wanted)).toEqual([]);
  } catch (e) { await editor.picture('library-failed', true); throw e; } finally { await editor.leave('library-drawn'); }
});
