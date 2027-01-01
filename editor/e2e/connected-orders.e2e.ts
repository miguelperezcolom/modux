import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('opts into child edits and bounded references in All fields and reopens the saved model', async () => {
  const editor = await browsing.open({ width: 1400, height: 850 });
  const { page, errors } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'useCases/place.yaml': 'id: place\nname: PlaceOrder\ninputModelId: command\nexposedAsRest: true\n',
      'aggregates/customer.yaml': 'id: customer\nname: Customer\n',
      'entities/line.yaml': 'id: line\nname: Line\nmodelId: detail\n',
      'models/detail.yaml': 'id: detail\nname: Detail\n',
      'models/command.yaml': 'id: command\nname: Command\nfields:\n  - {id: buyer, name: customerId, basicType: true, type: string, referenceAggregateId: customer}\n  - {id: items, name: lines, entityId: line, collection: true}\n',
    }));
  });
  await page.reload();
  await editor.show('place');
  const edit = page.locator('modux-all-fields [data-field="childEdits"] input');
  expect(await edit.isChecked()).toBe(false);
  await edit.check();
  await editor.show('command');
  await page.locator('modux-all-fields [data-piece="fields/buyer"] > .bar > .twist').click();
  const age = page.locator('modux-all-fields [data-field="fields/buyer/referenceMaxAgeSeconds"] input');
  await age.fill('60');
  await age.blur();
  const system = await editor.system();
  expect(system.useCases[0].childEdits).toBe(true);
  expect(system.models.find(m => m.id === 'command')?.fields).toMatchObject([
    { referenceAggregateId: 'customer', referenceMaxAgeSeconds: 60 }, { entityId: 'line', collection: true },
  ]);
  await page.reload();
  await editor.show('place');
  expect(await edit.isChecked()).toBe(true);
  const panel = page.locator('modux-all-fields .shape');
  await panel.locator('summary').click();
  expect(await panel.textContent()).toContain('60 s');
  expect(await panel.textContent()).toContain('lines[]');
  expect(errors).toEqual([]);
  await page.close();
});
