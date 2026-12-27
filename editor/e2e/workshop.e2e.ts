/** A workshop written on the board becomes elements of the model, and costs no more than drawing them. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('notes are written, converted and drawn in one gesture, and undone in one', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'boundedContexts/loans.yaml': 'id: loans\nname: Loans\n', 'roles/clerk.yaml': 'id: clerk\nname: Librarian\n',
  })));
  await page.reload();
  await page.locator('archi-shell select').filter({ hasText: 'New element of any type' }).selectOption('workshops');
  const named = page.locator('modux-workshop .title');
  await named.fill('How a book is lent');
  await named.press('Enter');
  await page.locator('modux-workshop').getByRole('button', { name: 'Close' }).click();
  await page.locator('archi-shell .row.child', { hasText: 'How a book is lent' }).click();
  const board = page.locator('modux-workshop .box'), fresh = board.getByLabel('New note', { exact: true });
  await board.getByLabel('Context', { exact: true }).selectOption('loans');

  // one note, two gestures: writing it and converting it — as dragging from the palette and naming it
  await fresh.fill('Book lent');
  await fresh.press('Enter');
  await board.getByRole('button', { name: 'Convert all (1)' }).click();
  const drawn = async () => { await editor.system(); return (await editor.view()).memberIds; };
  await expect.poll(drawn).toEqual(['event-book-lent']);
  expect((await editor.system()).boundedContexts[0].domainEventIds).toEqual(['event-book-lent']);

  // a whole list: pasting it and converting it, however many there are
  await fresh.fill('Command: Lend book\nActor: Librarian\nPolicy: Tell the member\nHotspot: What if they have three?\nBook returned');
  await fresh.press('Enter');
  await board.getByRole('button', { name: 'Convert all (4)' }).click();
  await expect.poll(drawn).toEqual(['event-book-lent', 'uc-lend-book', 'clerk', 'policy-tell-the-member', 'event-book-returned']);
  expect(await board.locator('.note .name').allInnerTexts()).toEqual(['Book lent', 'Lend book', 'Librarian', 'Tell the member', 'Book returned']);
  expect(await board.getByRole('status').innerText()).toBe('New in the model: 3. Already there, linked: 1.');
  if (process.env.SHOT) await page.screenshot({ path: process.env.SHOT });

  await board.getByRole('button', { name: 'to requirement' }).click();
  await expect.poll(async () => (await editor.system()).requirements?.[0].name).toBe('What if they have three?');

  await editor.leave('workshop');

  // the note follows its element, and goes to it
  await board.getByRole('button', { name: 'Lend book', exact: true }).click();
  await expect.poll(() => page.locator('archi-shell .row.child.sel').innerText()).toMatch(/LendBook/);

  // undo takes back the elements and the drawing at once
  await page.evaluate(() => { const ide = document.querySelector('modux-archi-ide') as unknown as { travel(d: string): void }; ide.travel('undo'); ide.travel('undo'); });
  await expect.poll(drawn).toEqual(['event-book-lent']);
  expect((await editor.system()).useCases ?? []).toEqual([]);
  await expect.poll(() => board.getByRole('button', { name: 'Convert all (4)' }).count()).toBe(1);
  expect(editor.errors).toEqual([]);
});

it('shows missing implementation details and opens the linked use case', async () => {
  const { page } = await browsing.open({ width: 1600, height: 1000 });
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'workshops/order.yaml': 'id: order\nname: Checkout\nnotes: [{id: step, kind: COMMAND, text: Charge, elementId: charge}]\n',
    'useCases/charge.yaml': 'id: charge\nname: Charge\n',
  })));
  await page.reload();
  await page.locator('archi-shell .row.child', { hasText: 'Checkout' }).click();
  const review = page.locator('[data-review-command]');
  await review.waitFor({ timeout: 5000 });
  expect(await page.locator('modux-workshop .note').textContent()).toContain('No bounded context · No steps · No scenarios');
  await review.click();
  await page.locator('archi-shell .props .tabs .on', { hasText: 'All fields' }).waitFor({ timeout: 5000 });
  expect(await page.locator('modux-workshop').count()).toBe(0);
});
