/**
 * An iPaaS drawn from nothing (`sample/patterns/ipaas`): the systems it talks to and how they are
 * called, each side's data, what becomes what, the steps of every use case and the process that
 * runs afterwards, with what undoes it. The panel only writes texts and details.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, SAMPLES, readSystem, type Piece } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

const IPAAS = readSystem(join(SAMPLES, 'patterns/ipaas/model-driven-store.yaml'));
const list = (x: unknown) => (x ?? []) as Piece[];
const named = (x: Piece) => x.name as string;

it('an iPaaS, drawn', async () => {
  const editor = await browsing.open({ width: 2400, height: 1500 });
  /** The id here of what the original calls otherwise. */
  const at = new Map<string, string>();
  const id = (original: unknown) => at.get(original as string) ?? (() => { throw new Error(`${String(original)} is not drawn`); })();
  const put = async (tool: string, e: Piece, x: number, y: number, inside?: string) => {
    at.set(e.id as string, await editor.drop(tool, named(e), x, y, inside));
  };
  try {
    // the contexts, with their use cases and the steps of each
    for (const [i, bc] of IPAAS.boundedContexts.entries()) {
      const x = -1700 + i * 520;
      await put('Context', bc, i ? x : 0, i ? -1000 : 0);
      if (!i) { await editor.zoomOut(5); await editor.move(id(bc.id), x, -1000); }
      await editor.grow(id(bc.id), 200, 330);
      for (const [j, uc] of (bc.useCaseIds as string[]).entries()) await put('Use case', IPAAS.useCases.find((u) => u.id === uc)!, x - 30 + j * 160, -960);
      for (const a of IPAAS.aggregates.filter((a) => (bc.aggregateIds as string[] | undefined)?.includes(a.id as string))) {
        await put('Aggregate', a, x + 150, -960);
        for (const op of list(a.operations)) await put('Operation', op, 0, 0, id(a.id));
      }
      for (const e of IPAAS.domainEvents.filter((e) => (bc.domainEventIds as string[] | undefined)?.includes(e.id as string))) await put('Event', e, x + 150, -780);
    }
    for (const uc of IPAAS.useCases) for (const step of list(uc.steps)) await put('Use case step', step, 0, 0, id(uc.id));
    // the data: an aggregate already has its model
    const state = IPAAS.aggregates[0];
    const models = IPAAS.models.filter((m) => m.id !== state.modelId);
    for (const [i, model] of models.entries()) {
      await put('Model', model, -1700 + (i % 6) * 260, i < 6 ? -420 : 0);
      for (const field of list(model.fields)) await put('Field', field, 0, 0, id(model.id));
    }
    for (const [i, mapping] of IPAAS.modelMappings.entries()) await put('Mapping', mapping, -1700 + i * 260, 280);
    // what is called outside
    for (const [i, gateway] of IPAAS.gateways.entries()) {
      await put('Gateway', gateway, -1700 + i * 300, 480);
      for (const op of list(gateway.operations)) await put('Gateway operation', op, 0, 0, id(gateway.id));
    }
    for (const [i, system] of IPAAS.externalSystems.entries()) await put('External system', system, -1700 + i * 300, 780);
    for (const [i, service] of IPAAS.services.entries()) await put('Service (deployment)', service, -600 + i * 340, 780);
    // and what happens afterwards
    const [process] = IPAAS.workflows;
    await put('Workflow', process, 600, 480);
    await editor.grow(id(process.id), 200, 60);
    for (const [i, step] of list(process.steps).entries()) await put('Step', step, 580 + i * 190, 520);
    const [agent] = IPAAS.roles;
    await put('Actor', agent, 300, -1000);

    await editor.picture('ipaas-boxes');

    // --- the lines
    for (const uc of IPAAS.useCases) {
      if (uc.inputModelId) await editor.connect(id(uc.id), id(uc.inputModelId), /is asked|takes|input/i);
      if (uc.outputModelId) await editor.connect(id(uc.id), id(uc.outputModelId), /answers|returns|output/i);
    }
    for (const e of IPAAS.domainEvents) await editor.connect(id(e.id), id(e.modelId), /carries/);
    // what becomes what, field by field
    for (const mapping of IPAAS.modelMappings) {
      await editor.connect(id(mapping.sourceModelId), id(mapping.id), /is the input of/);
      await editor.connect(id(mapping.id), id(mapping.targetModelId), /is the output of/);
      for (const rule of list(mapping.rules)) await editor.connect(id(rule.sourceFieldId), id(rule.targetFieldId), /is mapped to/);
    }
    for (const uc of IPAAS.useCases) for (const step of list(uc.steps)) {
      if (step.operationId) await editor.connect(id(step.id), id(step.operationId), /calls/);
      if (step.modelMappingId) await editor.connect(id(step.id), id(step.modelMappingId), /applies/);
      if (step.useCaseId) await editor.connect(id(step.id), id(step.useCaseId), /calls/);
      if (step.gatewayOperationId) await editor.connect(id(step.id), id(step.gatewayOperationId), /calls/);
      if (step.type === 'SaveAggregate') await editor.connect(id(step.id), id(step.aggregateId), /saves/);
    }
    for (const gateway of IPAAS.gateways) for (const op of list(gateway.operations)) {
      if (op.inputModelId) await editor.connect(id(op.id), id(op.inputModelId), /input|is asked|takes/i);
      if (op.outputModelId) await editor.connect(id(op.id), id(op.outputModelId), /output|answers|returns/i);
    }
    for (const system of IPAAS.externalSystems) await editor.connect(id(system.id), id(system.gatewayId), /is reached through/);
    for (const service of IPAAS.services) for (const gateway of (service.gatewayIds ?? []) as string[]) await editor.connect(id(service.id), id(gateway), /deploys/);
    await editor.connect(id(IPAAS.domainEvents[0].id), id(process.id), /starts/);
    for (const step of list(process.steps)) {
      await editor.connect(id(step.id), id(step.targetUseCaseId), /is done by/);
      if (step.compensationUseCaseId) await editor.connect(id(step.id), id(step.compensationUseCaseId), /is undone by/);
      for (const before of (step.dependsOnStepIds ?? []) as string[]) await editor.connect(id(before), id(step.id), /^After/);
    }
    for (const uc of (agent.allowedUseCaseIds ?? []) as string[]) await editor.connect(id(agent.id), id(uc), /uses/);

    await editor.picture('ipaas-drawn');
    await editor.complete(IPAAS);
    writeFileSync(join(import.meta.dirname, '.out/ipaas-drawn.in-the-panel.json'), JSON.stringify(editor.structure(), null, 1));
    expect(await editor.expectSame(IPAAS)).toEqual([]);
  } catch (e) { await editor.picture('ipaas-failed', true); throw e; } finally { await editor.leave('ipaas-drawn'); }
});
