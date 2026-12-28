/** A story told sentence by sentence becomes elements of the model, is played, and comes from Egon. */
import { readFileSync } from 'node:fs';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, type Editor } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

const begin = async (name: string): Promise<Editor> => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({ 'boundedContexts/loans.yaml': 'id: loans\nname: Loans\n', 'roles/clerk.yaml': 'id: clerk\nname: Librarian\n' })));
  await page.reload();
  await page.locator('archi-shell select').filter({ hasText: 'New element of any type' }).selectOption('stories');
  await page.locator('modux-story .title').fill(name);
  await page.locator('modux-story .title').press('Enter');
  return editor;
};

it('a story is told with the keyboard, converted and drawn in one gesture, and undone in one', async () => {
  const editor = await begin('A member takes a book'), { page } = editor, board = page.locator('modux-story .box');
  await board.getByLabel('Context', { exact: true }).selectOption('loans');
  const tell = async (...words: string[]) => {
    await board.getByLabel('Who', { exact: true }).last().focus();
    for (const [i, word] of words.entries()) { if (i) await page.keyboard.press('Tab'); await page.keyboard.type(word); }
    await page.keyboard.press('Enter');
  };
  await tell('Member', 'asks for', 'book', 'to the', 'Librarian');
  await tell('Librarian', 'writes down', 'loan', 'for the', 'member');
  await expect.poll(() => board.locator('li').count()).toBe(2);
  // people once, and a thing in each sentence
  await expect.poll(() => board.locator('.node').count()).toBe(4);
  expect(await board.locator('.line text').allTextContents()).toEqual(['1. asks for1. asks for', 'to theto the', '2. writes down2. writes down', 'for thefor the']);

  await board.getByRole('button', { name: 'Convert all (6)' }).click();
  const drawn = async () => { await editor.system(); return (await editor.view()).memberIds; };
  await expect.poll(drawn).toEqual(['role-member', 'model-book', 'clerk', 'model-loan', 'uc-asks-for-book', 'uc-writes-down-loan']);
  const system = await editor.system();
  expect(system.boundedContexts[0].useCaseIds).toEqual(['uc-asks-for-book', 'uc-writes-down-loan']);
  expect(system.roles.find((r) => r.id === 'clerk')!.allowedUseCaseIds).toEqual(['uc-writes-down-loan']);
  expect(await board.getByRole('status').innerText()).toBe('New in the model: 5. Already there, linked: 1.');

  // played: what has not been told is not there yet
  await board.getByRole('button', { name: 'Play' }).click();
  await expect.poll(() => board.locator('.node').count()).toBe(3);
  expect(await board.locator('li').count()).toBe(1);
  await board.getByRole('button', { name: 'Next', exact: false }).click();
  await expect.poll(() => board.locator('.line.now').count()).toBe(2);
  expect(await board.locator('.line').count()).toBe(4);
  if (process.env.SHOT) await page.screenshot({ path: process.env.SHOT });
  await board.getByRole('button', { name: 'Show all' }).click();
  await editor.leave('story');

  await page.evaluate(() => (document.querySelector('modux-archi-ide') as unknown as { travel(d: string): void }).travel('undo'));
  await expect.poll(drawn).toEqual([]);
  expect((await editor.system()).useCases ?? []).toEqual([]);
  await expect.poll(() => board.getByRole('button', { name: 'Convert all (6)' }).count()).toBe(1);
  expect(editor.errors).toEqual([]);
});

const DRAWN = JSON.stringify({ domain: {}, dst: [
  { type: 'domainStory:activity', id: 'c2', name: 'sends', number: 2, source: 'a2', target: 'w2' }, { type: 'domainStory:activity', id: 'c1', name: 'returns', number: 1, source: 'a1', target: 'w1' },
  { type: 'domainStory:activity', id: 'c3', name: 'to the', number: null, source: 'w2', target: 'a1' }, { type: 'domainStory:actorPerson', id: 'a1', name: 'Member' }, { type: 'domainStory:actorSystem', id: 'a2', name: 'Mail' },
  { type: 'domainStory:workObjectDocument', id: 'w1', name: 'Book' }, { type: 'domainStory:workObjectEmail', id: 'w2', name: 'Notice' }, { info: 'After three weeks' }] });

it('a story of Egon is brought from its file or pasted, and what another system does is not a use case', async () => {
  const editor = await begin('Story'), { page } = editor, board = page.locator('modux-story .box');
  const file = process.env.EGN ? readFileSync(process.env.EGN, 'utf8') : DRAWN;
  await board.locator('input[type=file]').setInputFiles({ name: 'Returning a book_2026-12-28.egn', mimeType: 'application/json', buffer: Buffer.from(file) });
  await expect.poll(() => board.locator('.title').inputValue()).toBe('Returning a book');
  await expect.poll(() => board.locator('.line').count()).toBeGreaterThan(2);
  if (process.env.EGN) { if (process.env.SHOT) await page.screenshot({ path: process.env.SHOT }); return; }
  expect((await editor.system()).stories[0]).toMatchObject({ description: 'After three weeks' });
  expect(await board.locator('li').nth(1).innerText()).toContain('Another system does it');

  await board.getByRole('button', { name: 'Convert all (5)' }).click();
  await expect.poll(async () => (await editor.system()).useCases?.map((u) => u.id)).toEqual(['uc-returns-book']);

  // pasted where sentences are written; anything else is said
  const paste = (text: string) => board.getByLabel('Who', { exact: true }).last().evaluate((input, data) => { const clip = new DataTransfer(); clip.setData('text', data); input.dispatchEvent(new ClipboardEvent('paste', { clipboardData: clip, bubbles: true, composed: true, cancelable: true })); }, text);
  await paste('{"not": "a story"}');
  await expect.poll(() => board.getByRole('status').innerText()).toBe('That is not a story of Egon.');
  await paste(DRAWN);
  await expect.poll(() => board.locator('li').count()).toBe(4);
  expect(editor.errors).toEqual([]);
});
