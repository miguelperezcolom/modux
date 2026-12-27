import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('models a tool loan review with separate completion and expiry routes from the project seed', async () => {
  const editor = await browsing.open({ width: 2100, height: 1300 });
  const { page } = editor;
  // Only the project that the IDE creates. Everything else is drawn or selected.
  await page.evaluate(() => localStorage.setItem('archi-harness-catalog', JSON.stringify({
    'projects/tools.yaml': 'id: tools\nname: Tools\npackageName: com.example.tools\noutputPath: generated\n',
  })));
  await page.reload();
  const panel = page.locator('archi-shell .props');
  const open = (id: string) => page.locator(`archi-shell .tree .row[data-id="${id}"]`).click();

  const context = await editor.drop('Context', 'Loans', -440, -300);
  await editor.move(context, -560, -150);
  await editor.grow(context, 390, 180);
  const request = await editor.drop('Use case', 'RequestLoan', -145, -65, context);
  const requested = await editor.drop('Event', 'LoanRequested', 120, -65, context);
  const approve = await editor.drop('Use case', 'ApproveLoan', -145, 75, context);
  const expire = await editor.drop('Use case', 'ExpireLoan', 120, 75, context);
  await editor.drop('Service (deployment)', 'Lending', -400, 245);
  const role = await editor.drop('Actor', 'Custodian', 500, -320);
  const workflow = await editor.drop('Workflow', 'LoanReview', 95, -140);
  await editor.grow(workflow, 380, 240);
  const review = await editor.drop('Step', 'Review', -150, 0, workflow);
  const accepted = await editor.drop('Step', 'Approved', 130, -70, workflow);
  const expired = await editor.drop('Step', 'Expired', 130, 80, workflow);

  const details = await editor.drop('Model', 'ReviewDetails', 540, 330);
  await editor.drop('Field', 'comment', 0, 0, details);
  const form = await editor.drop('Page', 'ReviewForm', 140, 330);
  await panel.locator('select:has(option[value="FORM"])').selectOption('FORM');
  await panel.locator(`select:has(option[value="${details}"])`).first().selectOption(details);

  for (const id of [request, approve, expire]) {
    await open(id);
    await panel.getByLabel(/Exposed/).check();
  }
  await editor.connect(request, requested, /publishes/);
  await editor.connect(requested, workflow, /starts/);
  await editor.connect(review, accepted, /After/);
  await open(accepted);
  await panel.getByLabel('Run use case').selectOption({ label: 'ApproveLoan' });
  await open(expired);
  await panel.getByLabel('Run use case').selectOption({ label: 'ExpireLoan' });
  await open(review);
  await panel.getByLabel('Assigned role').selectOption({ label: 'Custodian' });
  await panel.getByLabel('Task form').selectOption({ label: 'ReviewForm' });
  await panel.getByLabel('Deadline').fill('PT4H');
  await panel.getByLabel('Deadline').press('Enter');
  await panel.getByLabel('On timeout').selectOption({ label: 'Expired' });
  await editor.system();
  await page.reload();
  await open(review);
  expect(await panel.getByLabel('On timeout').inputValue()).toBe(expired);
  const system = await editor.system();
  expect(system.workflows[0]).toMatchObject({
    id: workflow, triggerEvent: 'LoanRequested', triggerUseCaseId: request,
    steps: [
      { id: review, roleId: role, formPageId: form, deadline: 'PT4H', timeoutStepId: expired },
      { id: accepted, targetUseCaseId: approve, dependsOnStepIds: [review] },
      { id: expired, targetUseCaseId: expire },
    ],
  });
  expect(editor.errors).toEqual([]);
  await editor.leave('loan-review');
});
