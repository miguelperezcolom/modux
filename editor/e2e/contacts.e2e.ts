/** A contact book (docs/specs/escalera/2-contactos.md): one aggregate with its rules, listed and edited on a screen, all in the editor. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('five requirements become a contact book that keeps its rules, with nothing left to write by hand', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'projects/agenda.yaml': 'id: agenda\nname: Agenda de contactos\npackageName: com.example.agenda\noutputPath: generated\n',
  })));
  await page.reload();
  const panel = page.locator('archi-shell .props');
  const open = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
  const put = async (label: string, text: string) => { const i = panel.getByLabel(label, { exact: true }); await i.fill(text); await i.press('Enter'); };

  // what is asked for, and the language it is spoken in
  await page.locator('select.newany').selectOption('functionalAnalyses');
  await panel.locator('.form input').first().fill('Agenda de contactos');
  await panel.locator('.form input').first().press('Enter');
  for (const asked of ['Dar de alta, ver, cambiar y borrar contactos', 'El nombre es obligatorio, y al menos un teléfono o un correo',
    'Un correo mal escrito no se admite', 'Buscar por una parte del nombre y filtrar por tipo', 'No puede haber dos contactos con el mismo correo'])
    await put('+ new requirement: what it asks for', asked);
  await editor.show('agenda');
  const locale = page.locator('modux-all-fields [data-field="defaultLocale"] input');
  await locale.fill('es'); await locale.blur();

  // from the outside in: the system, the context inside it, and what the context keeps
  const system = await editor.drop('System', 'Agenda de contactos', -250, -220);
  await editor.grow(system, 320, 220);
  const context = await editor.drop('Context', 'Agenda', -130, -60, system);
  await editor.grow(context, 100, 80);
  const contact = await editor.drop('Aggregate', 'Contacto', 0, 10, context);
  const type = await editor.drop('Enumeration', 'Tipo', -480, 120);
  for (const v of ['VECINO', 'PROVEEDOR', 'AYUNTAMIENTO']) {
    await panel.getByPlaceholder('New value').fill(v);
    await panel.getByPlaceholder('New value').press('Enter');
  }
  await editor.drop('Service (deployment)', 'Agenda', 330, -200);
  const app = await editor.drop('UI app', 'Agenda', 330, 80);
  await editor.connect(app, contact, /lists and e/);

  // its fields and its rules, all in the main tab
  await open(contact);
  for (const [name, of] of [['nombre'], ['telefono'], ['correo'], ['tipo', `enum:${type}`], ['notas']]) {
    await panel.getByRole('button', { name: '+ field' }).click();
    const row = panel.locator('.fieldrow').last();
    await row.locator('input').first().fill(name);
    await row.locator('input').first().press('Enter');
    if (of) await row.locator('select').first().selectOption(of);
    if (name === 'nombre') await row.getByLabel('Mandatory').check();
    if (name === 'correo') {
      await row.getByLabel("Data classification").selectOption("PII");
      await expect.poll(() => row.getByLabel("Data classification").inputValue()).toBe("PII");
      await row.getByTitle('+ rule').selectOption('Email');
      await row.getByLabel('Not repeated').check();
    }
  }
  await panel.locator('#new-invariant').fill('Telefono o correo');
  await panel.locator('#new-invariant').press('Enter');
  const rule = panel.locator('[data-invariant="Telefono o correo"] input');
  await rule.nth(0).fill('telefono is not empty or correo is not empty');
  await rule.nth(0).press('Enter');
  await rule.nth(1).fill('Pon al menos un teléfono o un correo');
  await rule.nth(1).press('Enter');

  for (const r of (await editor.system()).requirements) {
    await open(r.id as string);
    await put('+ something that resolves it…', 'Contacto (Aggregate)');
  }

  const made = await editor.system();
  expect(made.projects[0]).toMatchObject({ defaultLocale: 'es' });
  expect(made.boundedContexts[0]).toMatchObject({ parentSystemId: system, aggregateIds: [contact] });
  expect(made.aggregates[0]).toMatchObject({
    uniqueKeys: [['correo']],
    invariants: [{ name: 'Telefono o correo', conditions: [{ expression: 'telefono is not empty or correo is not empty', errorMessage: 'Pon al menos un teléfono o un correo' }] }],
  });
  expect(made.requirements).toHaveLength(5);
  expect(JSON.stringify(made.requirements).split(contact)).toHaveLength(6);
  expect(editor.errors).toEqual([]);
  await editor.leave('contacts');
});
