/**
 * What things do and what they protect, drawn: the steps of an operation (with a decision that
 * holds others), a flow that splits by a condition and comes together again, the rule of an
 * invariant, the rules of a field and the values of an enumeration. All with the palette, lines
 * and the main panel: «All fields» is never opened.
 */
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, type Piece } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });
const list = (x: unknown) => (x ?? []) as Piece[];

it('steps of an operation, a flow that splits, and what is not allowed', async () => {
  const editor = await browsing.open({ width: 2400, height: 1500 });
  const form = editor.page.locator('archi-shell .props .form');
  const type = async (selector: string, text: string) => { const at = form.locator(selector); await at.fill(text); await at.blur(); };
  try {
    const sales = await editor.drop('Context', 'Sales', 0, 0);
    await editor.zoomOut(4);
    await editor.move(sales, -900, -500);
    await editor.grow(sales, 700, 560);
    const order = await editor.drop('Aggregate', 'Order', -900, -330);
    const confirmed = await editor.drop('Event', 'OrderConfirmed', -560, -420);
    const review = await editor.drop('Use case', 'ReviewOrder', -560, -230);
    const ship = await editor.drop('Use case', 'ShipOrder', -380, -230);
    const close = await editor.drop('Use case', 'CloseOrder', -200, -230);

    // what the aggregate protects
    const positive = await editor.drop('Invariant', 'TotalNotNegative', 0, 0, order);
    await type('input[placeholder="total >= 0"]', 'total >= 0');
    await form.locator('input').nth(2).fill('An order cannot be negative'); await form.locator('input').nth(2).blur();

    // the state of the order, which the aggregate brought with it
    const state = (await editor.system()).aggregates.find((a) => a.id === order)!.modelId as string;
    await editor.place(state, 'Order', 200, -500);
    const total = await editor.drop('Field', 'total', 0, 0, state);
    const status = await editor.drop('Field', 'status', 0, 0, state);
    const kinds = await editor.drop('Enumeration', 'OrderStatus', 520, -500);
    for (const value of ['DRAFT', 'CONFIRMED']) { await form.locator('input[placeholder]').last().fill(value); await form.locator('input[placeholder]').last().press('Enter'); }
    await editor.connect(status, kinds);
    await editor.nothingSelected();
    await editor.page.locator(`archi-shell .tree .row[data-id="${state}"]`).click();
    const row = form.locator('.fieldrow').first();
    await row.locator('select').first().selectOption('integer');
    await row.locator('.flags select').last().selectOption('Max');
    await row.locator('input[data-rule="Max"]').fill('99999'); await row.locator('input[data-rule="Max"]').blur();

    // what it does when it is confirmed: a decision, with what is done in each case
    const confirm = await editor.drop('Operation', 'confirm', 0, 0, order);
    await editor.move(confirm, -720, -520);
    const change = await editor.drop('Operation step', 'markConfirmed', 0, 0, confirm);
    const big = await editor.drop('Operation step', 'isBig', 0, 0, confirm);
    // dropped on a step that is not a decision, it goes after it
    await form.locator('select[data-step-kind]').selectOption('If');
    await type('input[placeholder="total > 100"]', 'total > 1000');
    const announce = await editor.drop('Operation step', 'announce', 0, 0, big);
    await editor.connect(change, status, /sets/);
    await editor.connect(announce, confirmed, /publishes/);
    await editor.nothingSelected();
    await editor.page.locator(`archi-shell .tree .row[data-id="${big}"]`).click();
    await form.locator('button[data-branch="else"]').click();

    // and what happens afterwards: a big one is looked at first
    const flow = await editor.drop('Workflow', 'Fulfil', 0, 250);
    await editor.grow(flow, 1000, 160);
    const start = await editor.drop('Step', 'Check', -40, 330);
    const split = await editor.drop('Split', 'HowBig', 170, 330);
    const look = await editor.drop('Step', 'Review', 400, 290);
    const send = await editor.drop('Step', 'Ship', 400, 380);
    const join = await editor.drop('Join', 'Ready', 620, 330);
    const end = await editor.drop('Step', 'Close', 830, 330);
    await editor.connect(confirmed, flow, /starts/);
    await editor.connect(start, split);
    await editor.connect(split, look);
    await editor.connect(split, send);
    await editor.connect(look, join);
    await editor.connect(send, join);
    await editor.connect(join, end);
    for (const [step, useCase] of [[start, review], [look, review], [send, ship], [end, close]]) await editor.connect(step, useCase, /is done by/);
    await editor.nothingSelected();
    await editor.page.locator(`archi-shell .tree .row[data-id="${split}"]`).click();
    await form.locator('select').last().selectOption('EXCLUSIVE');
    await type(`input[data-branch="${look}"]`, 'total > 1000');
    await editor.nothingSelected();
    await editor.page.locator(`archi-shell .tree .row[data-id="${join}"]`).click();
    await form.locator('select').last().selectOption('ANY');
    // where it runs: a new service deploys what nobody deploys
    await editor.drop('Service (deployment)', 'shop', -700, 560);
    await editor.picture('behaviour-drawn');

    const drawn = await editor.system();
    const aggregate = drawn.aggregates.find((a) => a.id === order)!;
    expect(list(aggregate.invariants)).toMatchObject([{ id: positive, conditions: [{ expression: 'total >= 0', errorMessage: 'An order cannot be negative' }] }]);
    expect(list(aggregate.operations)).toMatchObject([{ id: confirm, name: 'confirm', steps: [
      { name: 'markConfirmed', type: 'SetField', fieldName: 'status' },
      { name: 'isBig', type: 'If', condition: 'total > 1000', then: [{ name: 'announce', type: 'PublishDomainEvent', domainEventId: confirmed }], else: [{ type: 'Custom' }] },
    ] }]);
    const model = drawn.models.find((x) => x.id === state)!;
    expect(list(model.fields).find((f) => f.id === total)).toMatchObject({ type: 'integer', validations: [{ type: 'Max', params: '99999' }] });
    expect(list(model.fields).find((f) => f.id === status)).toMatchObject({ enumId: kinds });
    expect(list(drawn.enums[0].values).map((v) => v.name)).toEqual(['DRAFT', 'CONFIRMED']);
    expect(drawn.workflowGateways.find((g) => g.id === split)).toMatchObject({ type: 'SPLIT', semantics: 'EXCLUSIVE', sourceIds: [start], targetIds: [look, send], branchConditions: [{ targetId: look, expression: 'total > 1000' }] });
    expect(drawn.workflowGateways.find((g) => g.id === join)).toMatchObject({ type: 'JOIN', semantics: 'ANY', sourceIds: [look, send], targetIds: [end] });
    expect(editor.errors).toEqual([]);
  } catch (e) { await editor.picture('behaviour-failed', true); throw e; } finally { await editor.leave('behaviour-drawn'); }
});

it('what two aggregates do together: a domain service, called by a use case', async () => {
  const editor = await browsing.open({ width: 2400, height: 1500 });
  try {
    const stock = await editor.drop('Context', 'Stock', 0, 0);
    await editor.zoomOut(4);
    await editor.move(stock, -700, -400);
    await editor.grow(stock, 900, 560);
    const item = await editor.drop('Aggregate', 'Item', -700, -240);
    const shelf = await editor.drop('Aggregate', 'Shelf', -450, -240);
    const add = await editor.drop('Operation', 'add', 0, 0, item);
    const take = await editor.drop('Operation', 'takeRoom', 0, 0, shelf);
    const storage = await editor.drop('Domain service', 'Storage', -200, -240);
    const store = await editor.drop('Operation', 'store', 0, 0, storage);
    const room = await editor.drop('Operation step', 'makeRoom', 0, 0, store);
    const count = await editor.drop('Operation step', 'count', 0, 0, store);
    await editor.connect(room, take, /calls/);
    await editor.connect(count, add, /calls/);
    const useCase = await editor.drop('Use case', 'StoreItem', 60, -240);
    const call = await editor.drop('Use case step', 'storeIt', 0, 0, useCase);
    await editor.connect(call, store, /calls/);
    // which shelf: there may be two of a kind
    const form = editor.page.locator('archi-shell .props .form');
    await editor.nothingSelected();
    await editor.page.locator(`archi-shell .tree .row[data-id="${room}"]`).click();
    await form.locator('input[placeholder*="origin"]').fill('destination'); await form.locator('input[placeholder*="origin"]').blur();
    const read = await editor.drop('Use case step', 'readShelf', 0, 0, useCase);
    await editor.connect(read, shelf, /reads/);
    await editor.nothingSelected();
    await editor.page.locator(`archi-shell .tree .row[data-id="${useCase}"]`).click();
    await form.locator(`input[data-step-as="${read}"]`).fill('destination'); await form.locator(`input[data-step-as="${read}"]`).blur();
    await editor.picture('domain-service-drawn');

    const drawn = await editor.system();
    expect(drawn.domainServices).toMatchObject([{ id: storage, name: 'Storage', operations: [{ id: store, steps: [
      { type: 'CallAggregateOperation', aggregateId: shelf, operationId: take, as: 'destination' },
      { type: 'CallAggregateOperation', aggregateId: item, operationId: add },
    ] }] }]);
    expect(drawn.useCases.find((u) => u.id === useCase)!.steps).toMatchObject([{ id: call, type: 'CallDomainService', domainServiceId: storage, operationId: store },
      { id: read, type: 'ReadAggregate', aggregateId: shelf, as: 'destination' }]);
    expect(editor.errors).toEqual([]);
  } catch (e) { await editor.picture('domain-service-failed', true); throw e; } finally { await editor.leave('domain-service-drawn'); }
});

it('one line of a list changes: a loop, and a step that sets a field of the element it is at', async () => {
  const editor = await browsing.open({ width: 2400, height: 1500 });
  const form = editor.page.locator('archi-shell .props .form');
  const type = async (selector: string, text: string) => { const at = form.locator(selector); await at.fill(text); await at.blur(); };
  const pick = async (id: string) => { await editor.nothingSelected(); await editor.page.locator(`archi-shell .tree .row[data-id="${id}"]`).click(); };
  try {
    const sales = await editor.drop('Context', 'Sales', 0, 0);
    await editor.zoomOut(4);
    await editor.move(sales, -900, -500);
    await editor.grow(sales, 700, 560);
    const order = await editor.drop('Aggregate', 'Order', -900, -330);
    const state = (await editor.system()).aggregates.find((a) => a.id === order)!.modelId as string;
    await editor.place(state, 'Order', 200, -500);
    const lines = await editor.drop('Field', 'lines', 0, 0, state);
    const line = await editor.drop('Model', 'Line', 520, -500);
    const picked = await editor.drop('Field', 'picked', 0, 0, line);
    await editor.connect(lines, line);
    await pick(state);
    await form.locator('.fieldrow').first().locator('.flags input[type=checkbox]').last().check();

    const pickAll = await editor.drop('Operation', 'pickAll', 0, 0, order);
    const each = await editor.drop('Operation step', 'eachLine', 0, 0, pickAll);
    await form.locator('select[data-step-kind]').selectOption('ForEach');
    await type('input[placeholder="lines"]', 'lines');
    await type('input[placeholder="line"]', 'line');
    const mark = await editor.drop('Operation step', 'markPicked', 0, 0, each);
    await editor.connect(mark, picked, /sets/);
    await pick(mark);
    await form.locator('input').last().fill("'yes'"); await form.locator('input').last().blur();
    const drop = await editor.drop('Operation step', 'takeOut', 0, 0, each);
    await form.locator('select[data-step-kind]').selectOption('RemoveItem');
    await editor.picture('list-element-drawn');

    const steps = async () => list(list((await editor.system()).aggregates.find((a) => a.id === order)!.operations)[0].steps);
    expect(await steps()).toMatchObject([{ id: each, type: 'ForEach', collection: 'lines', itemVar: 'line', body: [{ id: mark, type: 'SetField', fieldName: 'line.picked', value: "'yes'" }, { id: drop, type: 'RemoveItem' }] }]);
    // and it follows the field when that is called something else
    await pick(line);
    await form.locator('.fieldrow input').first().fill('collected'); await form.locator('.fieldrow input').first().blur();
    await expect.poll(steps).toMatchObject([{ body: [{ fieldName: 'line.collected' }, { id: drop }] }]);
    expect(editor.errors).toEqual([]);
  } catch (e) { await editor.picture('list-element-failed', true); throw e; } finally { await editor.leave('list-element-drawn'); }
});
