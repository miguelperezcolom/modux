import { afterAll, beforeAll, expect, it } from 'vitest';
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { Browsing, SAMPLES } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

// The harness exports the IDE's saved tree verbatim. The sample supplies the plugin POM only.
function checkGenerator(snapshot: string, scopeField: string) {
  if (process.env.MODUX_VERIFY_GENERATOR !== '1') return;
  const root = join(SAMPLES, '../editor/e2e/.out', snapshot);
  const exports = ['api', 'code', 'file', 'main', 'parser', 'tree', 'util']
    .map(pkg => `--add-exports=jdk.compiler/com.sun.tools.javac.${pkg}=ALL-UNNAMED`).join(' ');
  execFileSync('mvn', ['-B', '-f', join(SAMPLES, 'portable/pom.xml'), `-Dmodux.modelPath=${root}/.modux`,
    `-Dmodux.outputPath=${root}/generated`, 'modux:generate'], {
    env: { ...process.env, MAVEN_OPTS: `${process.env.MAVEN_OPTS ?? ''} ${exports}` }, stdio: 'inherit',
  });
  const api = JSON.parse(readFileSync(join(root, 'generated/orders/openapi.json'), 'utf8'));
  const post = api.paths['/v1/createorder'].post;
  expect(post.security).toEqual([{ gateway: [] }]);
  expect(post['x-modux-access']).toEqual({ context: 'sales', permission: 'orders.create', scopeField });
  expect(post.responses).toMatchObject({ 401: {}, 403: {} });
}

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
  await editor.leave('access-global');
  checkGenerator('access-global', '*');
  await access('permission').fill('bad:name');
  await access('apply').click();
  expect((await editor.system()).useCases[0].allowedScopes).toEqual(['modux-access:sales:orders.create:*']);
  await access('permission').fill('orders.create');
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
  await access('permission').scrollIntoViewIfNeeded();
  await editor.leave('access');
  checkGenerator('access', 'store');
});
