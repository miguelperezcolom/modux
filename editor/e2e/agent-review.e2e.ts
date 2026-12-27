import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('reviews declared tools, nested data, delegated agents and RAG sources before opening a use case', async () => {
  const { page, errors } = await browsing.open({ width: 1440, height: 900 });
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
  expect(errors).toEqual([]);
  await page.close();
});
