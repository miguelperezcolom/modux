import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('reviews declared tools, nested data, delegated agents and RAG sources before opening a use case', async () => {
  const editor = await browsing.open({ width: 1440, height: 900 });
  const { page, errors } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'aiAgents/orders.yaml': 'id: orders\nname: Order assistant\nallowedUseCaseIds: [look]\ndelegateAgentIds: [support]\nsystemPrompt: private-marker\n',
      'aiAgents/support.yaml': 'id: support\nname: Support\nallowedUseCaseIds: [change]\nragIds: [guide]\n',
      'useCases/look.yaml': 'id: look\nname: FindOrder\nexposedAsRest: true\nexposedAsMcp: true\naiOperationType: QUERY\ninputModelId: request\noutputModelId: details\n',
      'roles/desk.yaml': 'id: desk\nname: Desk\nallowedUseCaseIds: [look]\n',
      'useCases/change.yaml': 'id: change\nname: UpdateOrder\npublicAccess: true\n',
      'models/request.yaml': 'id: request\nname: Request\nfields: [{id: person, name: person, modelId: details}]\n',
      'models/details.yaml': 'id: details\nname: Details\nfields: [{id: phone, name: phone, piiClassification: PII}]\n',
      'workflows/w.yaml': 'id: w\nname: Order flow\nsteps: [{id: step, name: Assist, agentId: orders}]\n',
      'rags/guide.yaml': 'id: guide\nname: Notes\nsourceReadModelIds: [history]\ncontentSources: [{type: WEB, uri: private-marker}]\n',
      'readModels/history.yaml': 'id: history\nname: Customer history\nmodelId: details\n',
    }));
  });
  await page.reload();
  await page.getByRole('button', { name: 'AI agent review' }).click();
  const dialog = page.getByRole('dialog', { name: 'AI agent review' });
  await dialog.getByLabel('AI agent', { exact: true }).selectOption('orders');
  const tool = dialog.locator('[data-review-tool="look"]');
  for (const text of ['FindOrder', 'QUERY', 'REST ✓', 'MCP ✓', 'Desk', 'person.phone', 'PII']) {
    expect(await tool.textContent()).toContain(text);
  }
  expect(await dialog.textContent()).not.toContain('private-marker');
  expect(await dialog.textContent()).toContain('Order flow');
  const delegate = dialog.locator('[data-review-agent="support"]');
  for (const text of ['UpdateOrder', 'Unknown', 'Public', 'Customer history', 'WEB', 'PII']) {
    expect(await delegate.textContent()).toContain(text);
  }
  await dialog.getByLabel('AI agent', { exact: true }).selectOption('support');
  await tool.waitFor({ state: 'detached' });
  await delegate.getByRole('button', { name: 'UpdateOrder' }).click();
  await dialog.waitFor({ state: 'hidden' });
  await page.locator('modux-all-fields').waitFor();
  expect(await page.locator('modux-all-fields').evaluate(el => (el as HTMLElement & { elementId: string }).elementId)).toBe('change');
  await page.locator('archi-shell .props').getByRole('button', { name: 'Main', exact: true }).click();
  const operation = page.getByLabel('AI operation type');
  expect(await operation.inputValue()).toBe('');
  await operation.selectOption('COMMAND');
  const persisted = async () => (await editor.system()).useCases.find(uc => uc.id === 'change');
  const approver = page.getByLabel('Second approver role');
  await approver.selectOption('desk');
  expect(await persisted()).toMatchObject({ aiOperationType: 'COMMAND', approvalRoleId: 'desk', publicAccess: true });
  await page.reload();
  await page.locator('archi-shell .tree .row[data-id="change"]').click();
  expect(await operation.inputValue()).toBe('COMMAND');
  expect(await approver.inputValue()).toBe('desk');
  expect(await operation.isDisabled()).toBe(true);
  await approver.selectOption('');
  expect(await persisted()).not.toHaveProperty('approvalRoleId');
  await operation.selectOption('QUERY');
  expect((await persisted())?.aiOperationType).toBe('QUERY');
  await page.getByRole('button', { name: 'AI agent review' }).click();
  await dialog.getByLabel('AI agent', { exact: true }).selectOption('support');
  expect(await delegate.textContent()).toContain('QUERY');
  await dialog.getByRole('button', { name: 'Close' }).click();
  await operation.selectOption('');
  expect(await persisted()).not.toHaveProperty('aiOperationType');
  expect(errors).toEqual([]);
  await page.close();
});

it('assigns a manager to an authenticated command without granting new execution rights', async () => {
  const editor = await browsing.open({ width: 1440, height: 900 });
  const { page, errors } = editor;
  await page.evaluate(() => {
    localStorage.setItem('archi-harness-catalog', JSON.stringify({
      'aiAgents/reviewer.yaml': 'id: reviewer\nname: Ticket reviewer\nallowedUseCaseIds: [cancel]\n',
      'roles/manager.yaml': 'id: manager\nname: MANAGER\n',
      'roles/staff.yaml': 'id: staff\nname: STAFF\nallowedUseCaseIds: [cancel]\n',
      'roles/guest.yaml': 'id: guest\nname: Guest\nanonymous: true\n',
      'useCases/cancel.yaml': 'id: cancel\nname: CancelTickets\nexposedAsRest: true\nallowedRoles: [STAFF]\n',
    }));
  });
  await page.reload();
  await page.locator('archi-shell .tree .row[data-id="cancel"]').click();
  await page.getByLabel('AI operation type').selectOption('COMMAND');
  const approver = page.getByLabel('Second approver role');
  expect(await approver.locator('option[value="guest"]').count()).toBe(0);
  await editor.place('manager', 'MANAGER', -245, -90);
  await editor.place('staff', 'STAFF', -245, 100);
  await editor.place('cancel', 'CancelTickets', 130, 0);
  await editor.connect('manager', 'cancel', /independently approves/);
  await page.locator('archi-shell .tree .row[data-id="cancel"]').click();
  expect(await approver.inputValue()).toBe('manager');
  const command = (await editor.system()).useCases.find(uc => uc.id === 'cancel');
  expect(command).toMatchObject({ aiOperationType: 'COMMAND', approvalRoleId: 'manager', allowedRoles: ['STAFF'] });
  await approver.scrollIntoViewIfNeeded();
  await editor.picture('second-approver', true);
  await page.getByRole('button', { name: 'AI agent review' }).click();
  const dialog = page.getByRole('dialog', { name: 'AI agent review' });
  expect(await dialog.locator('[data-review-tool="cancel"]').textContent()).toContain('Second approver role · MANAGER');
  expect(errors).toEqual([]);
  await page.close();
});
