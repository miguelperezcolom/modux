import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('authors a protected portable REST use case from an empty project using only the editor', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  const panel = page.locator('archi-shell .props');
  const open = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
  async function setField(name: string, value: string) {
    const input = panel.locator(`modux-all-fields [data-field="${name}"] input`);
    await input.fill(value);
    await input.blur();
  }

  await editor.create('projects');
  await setField('name', 'Shop');
  await setField('packageName', 'com.example.shop');
  await setField('outputPath', 'generated');
  const context = await editor.drop('Context', 'Sales', -140, -130);
  await editor.grow(context, 220, 130);
  const create = await editor.drop('Use case', 'CreateOrder', -45, 0, context);
  const service = await editor.drop('Service (deployment)', 'Orders', 300, -170);
  await editor.show(service);
  await setField('targetProfile', 'python-fastapi');
  await panel.getByRole('button', { name: 'Main', exact: true }).click();

  async function addField(side: number, name: string) {
    await open(create);
    await panel.locator('.colorrow button').nth(side).click();
    await panel.getByRole('button', { name: '+ field' }).click();
    const row = panel.locator('.fieldrow').first();
    await row.locator('input').first().fill(name);
    await row.locator('input').first().press('Enter');
    return row;
  }
  const store = await addField(0, 'store');
  await store.locator('.flags select').selectOption('NotBlank');
  await addField(1, 'message');
  await open(create);
  await panel.getByRole('button', { name: '+ custom step' }).click();
  await panel.locator('.step textarea').fill('Create the order in the authorized store.');
  await panel.locator('.step textarea').blur();
  await panel.getByLabel(/Exposed \(POST/).check();
  const access = (field: string) => panel.locator(`[data-access="${field}"]`);
  await access('context').fill('sales');
  await access('permission').fill('orders.create');
  await access('scope').selectOption('*');
  await access('apply').click();
  expect((await editor.system()).useCases[0].allowedScopes).toEqual(['modux-access:sales:orders.create:*']);
  await access('scope').selectOption('store');
  await access('apply').click();
  const system = await editor.system();
  expect(system.useCases[0]).toMatchObject({ name: 'CreateOrder', exposedAsRest: true,
    allowedScopes: ['modux-access:sales:orders.create:store'] });
  expect(system.useCases[0].publicAccess ?? false).toBe(false);
  expect(system.projects[0].serviceIds).toEqual([service]);
  expect(system.boundedContexts[0].useCaseIds).toEqual([create]);
  await page.reload();
  await open(create);
  await expect.poll(() => access('scope').inputValue()).toBe('store');
  expect(await access('context').inputValue()).toBe('sales');
  expect(await access('permission').inputValue()).toBe('orders.create');
  expect(editor.errors).toEqual([]);
  await editor.leave('access');
});
