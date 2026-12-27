import { chromium } from 'playwright-core';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { resolve } from 'node:path';
import { Editor, readSystem } from './editor.js';

const endpoint = process.env.MODUX_IDE_TEST_PORT;
const root = process.env.MODUX_IDE_TEST_PROJECT;
let browser: Awaited<ReturnType<typeof chromium.connectOverCDP>>;
let editor: Editor;
beforeAll(async () => {
  if (!endpoint || !root) return;
  browser = await chromium.connectOverCDP('http://127.0.0.1:' + endpoint, { noDefaults: true });
  const page = browser.contexts()[0].pages().find(p => p.url().startsWith('http://modux-editor.localhost/'))!;
  page.setDefaultTimeout(5000);
  editor = new Editor(page);
  editor.system = async () => {
    await page.keyboard.press('Control+s'); await page.waitForTimeout(2600);
    return readSystem(resolve(root, '.modux'));
  };
  await page.locator('archi-shell .palette').waitFor();
});
afterAll(async () => { await browser?.close(); });

it.skipIf(!endpoint || !root || process.env.MODUX_IDE_CASE !== 'greetings')('draws greetings inside IntelliJ', async () => {
  const { page } = editor;
  expect(Object.keys(await editor.system())).toEqual(['projects']);
  const panel = page.locator('archi-shell .props');
  const open = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
  const put = async (label: string, text: string) => { const i = panel.getByLabel(label, { exact: true }); await i.fill(text); await i.press('Enter'); };

  // what is asked for
  await page.locator('select.newany').selectOption('functionalAnalyses');
  await panel.locator('.form input').first().fill('Hello World');
  await panel.locator('.form input').first().press('Enter');
  await put('+ new requirement: what it asks for', 'Greet a person by name');
  await put('+ new requirement: what it asks for', 'A name is required');
  await put('+ new use case: its name', 'Greet');

  // where it lives, and what deploys it
  const context = await editor.drop('Context', 'Greetings', -100, -200);
  await editor.grow(context, 120, 60);
  const greet = (await editor.system()).useCases[0].id as string;
  await editor.place(greet, 'Greet', 0, 0, context);
  await editor.drop('Service (deployment)', 'Greetings', 330, -170);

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
  await (await field(0, 'name')).locator('.flags input').first().check();
  await field(1, 'greeting');
  await open(greet);
  await panel.getByText('New mapping').click();
  await panel.getByTitle('What is done to it').selectOption({ label: 'text with fields' });
  await panel.locator('[data-target] input').fill('Hello, {name}');
  await panel.locator('[data-target] input').press('Enter');
  await panel.locator('[data-expose=ui]').check();

  for (const r of (await editor.system()).requirements) {
    await open(r.id as string);
    await put('+ something that resolves it…', 'Greet');
  }

  const system = await editor.system();
  expect(system.useCases[0]).toMatchObject({ name: 'Greet', exposedAsUi: true, steps: [{ type: 'ApplyModelMapping' }] });
  expect(system.modelMappings[0].rules).toMatchObject([{ expressions: [{ transform: 'TEMPLATE', argument: 'Hello, {name}' }] }]);
  expect(system.boundedContexts[0].useCaseIds).toEqual([greet]);
  expect(system.requirements).toHaveLength(2);
  expect(JSON.stringify(system.requirements).split(greet)).toHaveLength(3);
  expect(editor.errors).toEqual([]);
});

it.skipIf(!endpoint || !root || process.env.MODUX_IDE_CASE !== 'contacts')('draws contacts inside IntelliJ', async () => {
  const { page } = editor;
  expect(Object.keys(await editor.system())).toEqual(['projects']);
  const panel = page.locator('archi-shell .props');
  const open = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();
  const put = async (label: string, text: string) => { const i = panel.getByLabel(label, { exact: true }); await i.fill(text); await i.press('Enter'); };

  // what is asked for, and the language it is spoken in
  await page.locator('select.newany').selectOption('functionalAnalyses');
  await panel.locator('.form input').first().fill('Contact book');
  await panel.locator('.form input').first().press('Enter');
  for (const asked of ['Create, view, edit and delete contacts', 'Require a name and a phone or email',
    'Reject malformed email addresses', 'Find contacts by name and category', 'Keep email addresses unique'])
    await put('+ new requirement: what it asks for', asked);
  await editor.show('contacts');
  const locale = page.locator('modux-all-fields [data-field="defaultLocale"] input');
  await locale.fill('en'); await locale.blur();

  // from the outside in: the system, the context inside it, and what the context keeps
  const system = await editor.drop('System', 'Contact book', -250, -220);
  await editor.grow(system, 320, 220);
  const context = await editor.drop('Context', 'Directory', -130, -60, system);
  await editor.grow(context, 100, 80);
  const contact = await editor.drop('Aggregate', 'Contact', 0, 10, context);
  const type = await editor.drop('Enumeration', 'Category', -480, 120);
  for (const v of ['NEIGHBOUR', 'SUPPLIER', 'COUNCIL']) {
    await panel.getByPlaceholder('New value').fill(v);
    await panel.getByPlaceholder('New value').press('Enter');
  }
  await editor.drop('Service (deployment)', 'Directory', 330, -200);
  const app = await editor.drop('UI app', 'Directory', 330, 80);
  await editor.connect(app, contact, /lists and e/);

  // its fields and its rules, all in the main tab
  await open(contact);
  for (const [name, of] of [['name'], ['phone'], ['email'], ['category', `enum:${type}`], ['notes']]) {
    await panel.getByRole('button', { name: '+ field' }).click();
    const row = panel.locator('.fieldrow').last();
    await row.locator('input').first().fill(name);
    await row.locator('input').first().press('Enter');
    if (of) await row.locator('select').first().selectOption(of);
    if (name === 'name') await row.getByLabel('Mandatory').check();
    if (name === 'email') {
      await row.getByTitle('+ rule').selectOption('Email');
      await row.getByLabel('Not repeated').check();
    }
  }
  await panel.locator('#new-invariant').fill('Phone or email');
  await panel.locator('#new-invariant').press('Enter');
  const rule = panel.locator('[data-invariant="Phone or email"] input');
  await rule.nth(0).fill('phone is not empty or email is not empty');
  await rule.nth(0).press('Enter');
  await rule.nth(1).fill('Enter a phone number or an email address');
  await rule.nth(1).press('Enter');

  for (const r of (await editor.system()).requirements) {
    await open(r.id as string);
    await put('+ something that resolves it…', 'Contact (Aggregate)');
  }

  const made = await editor.system();
  expect(made.projects[0]).toMatchObject({ defaultLocale: 'en' });
  expect(made.boundedContexts[0]).toMatchObject({ parentSystemId: system, aggregateIds: [contact] });
  expect(made.aggregates[0]).toMatchObject({
    uniqueKeys: [['email']],
    invariants: [{ name: 'Phone or email', conditions: [{ expression: 'phone is not empty or email is not empty', errorMessage: 'Enter a phone number or an email address' }] }],
  });
  expect(made.requirements).toHaveLength(5);
  expect(JSON.stringify(made.requirements).split(contact)).toHaveLength(6);
  expect(editor.errors).toEqual([]);
});
