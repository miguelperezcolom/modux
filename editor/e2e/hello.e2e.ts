/** Hello world (docs/specs/escalera/1-hola-mundo.md), from what is asked for to a system that can be generated, all in the editor. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('two requirements become a screen that greets, with nothing left to write by hand', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'projects/hola-mundo.yaml': 'id: hola-mundo\nname: Hola mundo\npackageName: com.example.holamundo\noutputPath: generated\n',
  })));
  await page.reload();
  const panel = page.locator('archi-shell .props');
  const open = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
  const put = async (label: string, text: string) => { const i = panel.getByLabel(label, { exact: true }); await i.fill(text); await i.press('Enter'); };

  // what is asked for
  await page.locator('select.newany').selectOption('functionalAnalyses');
  await panel.locator('.form input').first().fill('Hola mundo');
  await panel.locator('.form input').first().press('Enter');
  await put('+ new requirement: what it asks for', 'Una persona escribe su nombre y el sistema la saluda');
  await put('+ new requirement: what it asks for', 'Sin nombre no hay saludo');
  await put('+ new use case: its name', 'Saludar');

  // where it lives, and what deploys it
  const context = await editor.drop('Context', 'Saludos', -100, -200);
  await editor.grow(context, 120, 60);
  const greet = (await editor.system()).useCases[0].id as string;
  await editor.place(greet, 'Saludar', 0, 0, context);
  await editor.drop('Service (deployment)', 'Saludos', 330, -170);

  // what goes in, what comes out, and how one becomes the other
  const field = async (side: number, name: string) => {
    await open(greet);
    await panel.locator('.colorrow button').nth(side).click();
    await panel.getByRole('button', { name: '+ field' }).click();
    const row = panel.locator('.fieldrow').first();
    await row.locator('input').first().fill(name);
    await row.locator('input').first().press('Enter');
    return row;
  };
  await (await field(0, 'nombre')).locator('.flags input').first().check();
  await field(1, 'saludo');
  await open(greet);
  await panel.getByText('New mapping').click();
  await panel.getByTitle('What is done to it').selectOption({ label: 'text with fields' });
  await panel.locator('[data-target] input').fill('Hola, {nombre}');
  await panel.locator('[data-target] input').press('Enter');
  await panel.locator('[data-expose=ui]').check();

  for (const r of (await editor.system()).requirements) {
    await open(r.id as string);
    await put('+ something that resolves it…', 'Saludar');
  }

  const system = await editor.system();
  expect(system.useCases[0]).toMatchObject({ name: 'Saludar', exposedAsUi: true, steps: [{ type: 'ApplyModelMapping' }] });
  expect(system.modelMappings[0].rules).toMatchObject([{ expressions: [{ transform: 'TEMPLATE', argument: 'Hola, {nombre}' }] }]);
  expect(system.boundedContexts[0].useCaseIds).toEqual([greet]);
  expect(system.requirements).toHaveLength(2);
  expect(JSON.stringify(system.requirements).split(greet)).toHaveLength(3);
  expect(editor.errors).toEqual([]);
  await editor.leave('hello');
});
