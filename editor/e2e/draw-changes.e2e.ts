/**
 * What the tables of somebody else say, drawn from nothing: several changes that become one event
 * (`sample/patterns/agregacion`), and changes and messages that turn into what is known here before
 * they reach a use case or a read model (`sample/patterns/traduccion`); and an event of those that
 * starts a process, with who may run what (`sample/patterns/pedidos`); and what an old system keeps,
 * copied until it is taken over (`sample/patterns/relevo`). The panel only writes the details.
 */
import { join } from 'node:path';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, SAMPLES, readSystem, type Piece, type System } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

const list = (x: unknown) => (x ?? []) as Piece[];

it.each(['agregacion', 'traduccion', 'pedidos', 'relevo'])('%s, drawn', async (name) => {
  const system: System = readSystem(join(SAMPLES, 'patterns', name, 'model-driven-store.yaml'));
  const all = (type: string) => list(system[type]);
  const editor = await browsing.open({ width: 2400, height: 1500 });
  /** The id here of what the original calls otherwise. */
  const at = new Map<string, string>();
  const id = (original: unknown) => at.get(original as string) ?? (() => { throw new Error(`${String(original)} is not drawn`); })();
  const put = async (tool: string, e: Piece, x: number, y: number, inside?: string) => {
    at.set(e.id as string, await editor.drop(tool, e.name as string, x, y, inside));
  };
  try {
    // --- the boxes
    const [context] = all('boundedContexts');
    await put('Context', context, 0, 0);
    await editor.zoomOut(5);
    await editor.move(id(context.id), -1500, -900);
    await editor.grow(id(context.id), 900, 330);
    for (const [i, a] of all('aggregates').entries()) await put('Aggregate', a, -1500 + i * 180, -860);
    for (const [i, uc] of all('useCases').entries()) {
      await put('Use case', uc, -1500 + i * 180, -680);
      for (const step of list(uc.steps)) await put('Use case step', step, 0, 0, id(uc.id));
    }
    for (const [i, e] of all('integrationEvents').entries()) await put('Integration event', e, -900 + i * 180, -860);
    for (const [i, a] of all('eventAggregations').entries()) await put('Event aggregation', a, -900 + i * 180, -680);
    for (const [i, s] of all('subscriptions').entries()) await put('Subscription', s, -1100 + i * 180, -680);
    for (const [i, p] of all('projections').entries()) await put('Projector', p, -720 + i * 180, -680);
    for (const [i, r] of all('readModels').entries()) await put('Read model', r, -720 + i * 180, -860);
    for (const [i, x] of all('externalSystems').entries()) {
      await put('External system', x, i * 400, -860);
      await editor.grow(id(x.id), 500, 60);
      for (const [j, table] of list(x.tables).entries()) await put('External table', table, i * 400 + j * 180, -820);
    }
    // an aggregate is born with the model of what it keeps: it is in the catalog, and only has to be shown
    const states = new Map(all('aggregates').map((a) => [a.modelId, a.id]));
    const own = new Map((await editor.system()).aggregates?.map((a) => [a.id, a.modelId as string]));
    for (const [i, model] of all('models').entries()) {
      const x = -1500 + (i % 7) * 260, y = i < 7 ? -350 : 50;
      if (states.has(model.id)) {
        at.set(model.id as string, own.get(id(states.get(model.id)))!);
        await editor.place(id(model.id), model.name as string, x, y);
      } else await put('Model', model, x, y);
      for (const field of list(model.fields)) await put('Field', field, 0, 0, id(model.id));
    }
    for (const [i, e] of all('enums').entries()) await put('Enumeration', e, 400 + i * 180, 420);
    for (const [i, mapping] of all('modelMappings').entries()) await put('Mapping', mapping, -1500 + i * 260, 420);
    for (const [i, r] of all('roles').entries()) await put('Actor', r, i * 180, -640);
    for (const w of all('workflows')) {
      await put('Workflow', w, 0, -480);
      await editor.grow(id(w.id), 300, 60);
      for (const [i, step] of list(w.steps).entries()) await put('Step', step, i * 190 - 20, -440);
    }
    await editor.picture(`${name}-boxes`);

    // --- the lines
    for (const model of all('models')) for (const field of list(model.fields)) {
      if (field.modelId ?? field.enumId) await editor.connect(id(field.id), id(field.modelId ?? field.enumId), /is of type/);
    }
    for (const x of all('externalSystems')) for (const table of list(x.tables)) if (table.modelId) await editor.connect(id(table.id), id(table.modelId), /has the fields of/);
    for (const m of all('modelMappings')) {
      await editor.connect(id(m.sourceModelId), id(m.id), /is the input of/);
      await editor.connect(id(m.id), id(m.targetModelId), /is the output of/);
      for (const rule of list(m.rules)) if (rule.sourceFieldId && rule.targetFieldId) await editor.connect(id(rule.sourceFieldId), id(rule.targetFieldId), /is mapped to/);
    }
    for (const e of all('integrationEvents')) if (e.payloadModelId) await editor.connect(id(e.id), id(e.payloadModelId), /carries/);
    for (const a of all('eventAggregations')) {
      for (const source of list(a.sources)) {
        await editor.connect(id(source.externalTableId ?? source.eventId), id(a.id), source.many ? /waits for several/ : /waits for one/);
        if (source.modelMappingId) await editor.connect(id(a.id), id(source.modelMappingId), /applies/);
      }
      await editor.connect(id(a.id), id(a.integrationEventId), /when it is complete/);
      if (a.changedEventId) await editor.connect(id(a.id), id(a.changedEventId), /changes afterwards/);
    }
    for (const s of all('subscriptions')) {
      if (s.externalTableId) await editor.connect(id(s.externalTableId), id(s.id), /listens to the changes of/);
      if (s.inputModelId) await editor.connect(id(s.id), id(s.inputModelId), /has the fields of/);
      for (const action of list(s.actions)) {
        await editor.connect(id(s.id), id(action.useCaseId ?? action.aggregateId), action.useCaseId ? /fires/ : /keeps a copy of/);
        if (action.modelMappingId) await editor.connect(id(s.id), id(action.modelMappingId), /applies/);
      }
    }
    for (const p of all('projections')) {
      await editor.connect(id(p.id), id(p.sourceExternalTableId), /reads/);
      await editor.connect(id(p.id), id(p.readModelId), /writes/);
      if (p.modelMappingId) await editor.connect(id(p.id), id(p.modelMappingId), /applies/);
    }
    for (const r of all('readModels')) if (r.modelId) await editor.connect(id(r.id), id(r.modelId), /has the fields of/);
    for (const uc of all('useCases')) {
      if (uc.inputModelId) await editor.connect(id(uc.id), id(uc.inputModelId), /input/);
      for (const step of list(uc.steps)) if (step.aggregateId) await editor.connect(id(step.id), id(step.aggregateId), /saves/);
    }
    for (const r of all('roles')) for (const uc of (r.allowedUseCaseIds ?? []) as string[]) await editor.connect(id(r.id), id(uc), /uses/);
    for (const w of all('workflows')) {
      const event = all('integrationEvents').find((e) => e.name === w.triggerEvent)!;
      await editor.connect(id(event.id), id(w.id), /starts/);
      for (const step of list(w.steps)) await editor.connect(id(step.id), id(step.targetUseCaseId), /is done by/);
    }
    await editor.picture(`${name}-drawn`);

    // --- and the details
    await editor.complete(system);
    expect(await editor.expectSame(system)).toEqual([]);
  } catch (e) { await editor.picture(`${name}-failed`, true); throw e; } finally { await editor.leave(`${name}-drawn`); }
});
