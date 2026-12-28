/**
 * A tool library (docs/specs/escalera/3-prestamo-herramientas.md), from the document to a model that generates: its functional
 * analysis, how the work is done, a workshop, and the design, all in the editor.
 */
import { join } from 'node:path';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, readSystem } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

const ASKED = [
  ['RF-01', 'The manager adds and changes tools, categories and members'], ['RF-02', 'The manager lends a tool to a member, for 7 days'],
  ['RF-03', 'Only what is available is lent, and only to members up to date with the payments'], ['RF-04', 'A member cannot have more than 3 tools at once'],
  ['RF-05', 'The manager writes down the return; if it comes back broken, it stays broken with a note'], ['RF-06', 'A broken tool is repaired or retired; what is retired is never lent again'],
  ['RF-07', 'Each member sees their loans, and not those of the others'], ['RNF-01', 'One has to sign in to enter'], ['RNF-02', 'When something is refused, the message says why in words the manager understands'],
];

it('a document becomes a model that generates, without leaving the editor', async () => {
  const editor = await browsing.open({ width: 1700, height: 1050 }), { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({ 'projects/tool-library.yaml': 'id: tool-library\nname: Tool library\npackageName: com.example.tools\noutputPath: system\n' })));
  await page.reload();
  const panel = page.locator('archi-shell .props'), any = page.locator('select.newany');
  const step = (what: string) => console.log(`-- ${what}`);

  step('functional analysis');
  await any.selectOption('functionalAnalyses');
  await panel.locator('.form input').first().fill('Tool library');
  await panel.locator('.form input').first().press('Enter');
  await panel.getByLabel('+ new requirement: what it asks for', { exact: true }).evaluate((input, data) => {
    const clip = new DataTransfer(); clip.setData('text', data);
    input.dispatchEvent(new ClipboardEvent('paste', { clipboardData: clip, bubbles: true, composed: true, cancelable: true }));
  }, ASKED.map(([code, text]) => `- **${code}.** ${text}`).join('\n'));
  expect((await editor.system()).requirements.map((r) => [r.code, r.name])).toEqual(ASKED);

  step('workshop');
  await any.selectOption('workshops');
  const board = page.locator('modux-workshop .box');
  await board.locator('.title').fill('Lending a tool'); await board.locator('.title').press('Enter');
  const fresh = board.getByLabel('New note', { exact: true });
  await fresh.fill(['Actor: Manager', '+ Command: Lend tool', '+ Aggregate: Tool', 'Aggregate: Loan', '+ Aggregate: Member', '+ Hotspot: Can a loan be extended? How many times?', 'Command: Return tool', 'Command: Repair tool', '+ Command: Retire tool'].join('\n'));
  await fresh.press('Enter');
  await board.getByRole('button', { name: /Convert all/ }).click();
  await board.getByRole('button', { name: 'to decision' }).click();
  await editor.picture('tools-workshop', true);
  await board.getByRole('button', { name: 'Close' }).click();

  step('story');
  await any.selectOption('stories');
  const story = page.locator('modux-story .box');
  await story.locator('.title').fill('A member takes a drill'); await story.locator('.title').press('Enter');
  for (const words of [['Member', 'asks for', 'tool', 'to the', 'Manager'], ['Manager', 'lends', 'tool', 'to the', 'Member'], ['Member', 'brings back', 'tool', 'to the', 'Manager'], ['Manager', 'returns', 'tool']]) {
    await story.getByLabel('Who', { exact: true }).last().focus();
    for (const [i, word] of words.entries()) { if (i) await page.keyboard.press('Tab'); await page.keyboard.type(word); }
    await page.keyboard.press('Enter');
  }
  await expect.poll(() => story.locator('li').count()).toBe(4);
  // the same acts, told as people say them: they are the use cases of the workshop
  await story.getByLabel('What sentence 2 is in the model').selectOption({ label: 'Lend tool' });
  await story.getByLabel('What sentence 4 is in the model').selectOption({ label: 'Return tool' });
  await editor.picture('tools-story', true);
  const was = await editor.system();
  console.log(JSON.stringify({ roles: was.roles, useCases: was.useCases.map((u) => u.name), aggregates: was.aggregates.map((a) => a.name), models: was.models.map((m) => m.name), decisions: was.decisions }));
  await story.getByRole('button', { name: 'Close' }).click();

  step('design');
  const system = await editor.drop('System', 'Tool library', -250, -260);
  await editor.grow(system, 320, 220);
  const context = await editor.drop('Context', 'Lending', -130, -60, system);
  await editor.drop('Service (deployment)', 'Lending', 360, -240);
  await editor.picture('tools-design', true);
  console.log(system, context);
  expect(editor.errors).toEqual([]);

  step('the rest, in the panel');
  await editor.complete(readSystem(join(import.meta.dirname, 'systems/tool-library')));
  await editor.leave('tools');
  expect(editor.errors).toEqual([]);
}, 170_000);
