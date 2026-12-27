/** What the check finds: choosing one shows its element, and a field with no origin is added from there. */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('a field nothing gives a value to is added to the command in one click, and can be undone', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'models/m-command.yaml': 'id: m-command\nname: PayCommand\nfields:\n- {id: f1, name: orderId, basicType: true, type: string}\n',
    'useCases/uc-pay.yaml': 'id: uc-pay\nname: Pay\ninputModelId: m-command\n',
  })));
  await page.reload();
  await page.getByRole('button', { name: 'Check', exact: true }).click();
  const box = page.locator('modux-findings .box');
  await expect.poll(() => box.innerText()).toMatch(/Warnings \(1\)[\s\S]*total of the event Paid/);
  // only what is in the files can take a field
  expect(await box.getByRole('button', { name: /Derived/ }).count()).toBe(0);
  await box.getByRole('button', { name: 'Pay', exact: true }).click();
  await expect.poll(() => page.locator('archi-shell .row.child.sel').innerText()).toMatch(/Pay/);

  await box.getByRole('button', { name: 'Add total to PayCommand' }).click();
  expect(await box.getByRole('button', { name: /total added/ }).isDisabled()).toBe(true);
  const command = async () => (await editor.system()).models.find((m) => m.id === 'm-command')!.fields as { name: string; type: string }[];
  await expect.poll(async () => (await command()).map((f) => `${f.name}:${f.type}`)).toEqual(['orderId:string', 'total:number']);
  await box.getByRole('button', { name: 'Check again' }).click();
  await expect.poll(() => box.innerText()).toMatch(/the model is fine/);

  await page.evaluate(() => (window as unknown as { __moduxUndo(): void }).__moduxUndo());
  await expect.poll(async () => (await command()).map((f) => f.name)).toEqual(['orderId']);
  await box.getByRole('button', { name: 'Close', exact: true }).click();
  await expect.poll(() => page.locator('modux-findings').count()).toBe(0);
  expect(editor.errors).toEqual([]);
});

it('what the code of a custom step does is declared in one click, and Event Modeling tells it', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  const { page } = editor;
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'models/m-command.yaml': 'id: m-command\nname: C\nfields:\n- {id: f1, name: total, basicType: true, type: string}\n',
    'useCases/uc-code.yaml': 'id: uc-code\nname: FindLate\nsteps:\n- {id: s, name: find, type: Custom}\n',
    'domainEvents/late.yaml': 'id: late\nname: LoanLate\n',
  })));
  await page.reload();
  await page.getByRole('button', { name: 'Check', exact: true }).click();
  const box = page.locator('modux-findings .box');
  await box.getByRole('button', { name: 'Declare that it publishes LoanLate' }).click();
  expect(await box.getByRole('button', { name: 'LoanLate: declared' }).isDisabled()).toBe(true);
  await expect.poll(async () => (await editor.system()).useCases[0].steps).toEqual([{ id: 's', name: 'find', type: 'Custom', publishesEventIds: ['late'] }]);
  await box.getByRole('button', { name: 'Check again' }).click();
  await expect.poll(() => box.innerText()).toMatch(/the model is fine/);
  await page.locator('archi-shell').getByRole('button', { name: 'Event Modeling', exact: true }).click();
  await expect.poll(() => page.locator('modux-timeline .note.leaves b').allInnerTexts()).toEqual(['LoanLate']);
  expect(editor.errors).toEqual([]);
});
