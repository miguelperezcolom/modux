import { describe, expect, it } from 'vitest';
import { applyAll, CommandError } from '../apply.js';
import { ROOT_TYPES, candidates, everything, fieldAt, fieldsOf, locate, rootDef, targetsOf, valueAt, type Field, type Path } from '../schema.js';
import { ModelStore, type Element } from '../store.js';

/** A value the field takes that survives being stored. Nested pieces, down to a depth. */
function sample(f: Field, depth = 0): unknown {
  switch (f.kind) {
    case 'text': return f.examples?.[0] ?? 'some text';
    case 'ref': return 'other-1';
    case 'refs': return ['other-1', 'other-2'];
    case 'texts': return ['one', 'two'];
    case 'grid': return [['a', 'b'], ['c', 'd']];
    case 'map': return { key: 'value' };
    case 'bool': return true;
    case 'int': return 7;
    case 'number': return 1.5;
    case 'enum': return f.values!.at(-1);
    case 'object': return piece(f.of!, depth + 1);
    case 'list': return [piece(f.of!, depth + 1)];
  }
}
const piece = (def: string, depth: number) => Object.fromEntries(fieldsOf(def)
  .filter((f) => depth < 3 || !f.of).map((f) => [f.name, f.name === 'id' ? `${def}-1` : sample(f, depth)]));

const set = (store: ModelStore, type: string, id: string, path: Path, value: unknown) =>
  applyAll(store, [{ kind: 'set-element-field', type, id, path, value }]);

describe('everything the model accepts can be written from the editor', () => {
  it.each(ROOT_TYPES)('%s: created, every field set, and deleted', (type) => {
    const store = ModelStore.from({ projects: [{ id: 'p-1', name: 'P' }] });
    applyAll(store, [{ kind: 'add-element', type, id: 'el-1', name: 'It' }]);
    for (const f of fieldsOf(rootDef(type)!)) {
      if (f.name === 'id') continue;
      const value = sample(f);
      set(store, type, 'el-1', [f.name], value);
      expect(store.get(type, 'el-1')![f.name], f.name).toEqual(value);
    }
    applyAll(store, [{ kind: 'remove-element', type, id: 'el-1' }]);
    expect(store.has(type, 'el-1')).toBe(false);
  });

  it('knows how to draw every field, at any depth', () => {
    const seen = new Set<string>();
    const visit = (def: string) => {
      if (seen.has(def)) return;
      seen.add(def);
      expect(fieldsOf(def).length, def).toBeGreaterThan(0);
      for (const f of fieldsOf(def)) if (f.of) visit(f.of);
    };
    ROOT_TYPES.forEach((type) => visit(rootDef(type)!));
    expect(seen.size).toBeGreaterThan(100);
  });
});

describe('set-element-field', () => {
  const store = () => ModelStore.from({
    aggregates: [{ id: 'agg-1', name: 'Order', operations: [{ id: 'op-1', name: 'confirm' }] }],
  });
  it('reaches a nested piece by its id, and builds what is missing on the way', () => {
    const s = store();
    set(s, 'aggregates', 'agg-1', ['operations', 'op-1', 'steps', 0, 'type'], 'SetField');
    expect(s.get('aggregates', 'agg-1')!.operations).toEqual([{ id: 'op-1', name: 'confirm', steps: [{ type: 'SetField' }] }]);
  });
  it('builds a nested object that was not there', () => {
    const s = ModelStore.from({ projections: [{ id: 'pr-1', name: 'P' }] });
    const field = fieldsOf('CounterEntity').find((f) => f.kind === 'text' && f.name !== 'id')!;
    set(s, 'projections', 'pr-1', ['counter', field.name], 'x');
    expect(s.get('projections', 'pr-1')!.counter).toEqual({ [field.name]: 'x' });
  });
  it('clears a field with nothing', () => {
    const s = store();
    set(s, 'aggregates', 'agg-1', ['operations', 'op-1', 'name'], undefined);
    expect(s.get('aggregates', 'agg-1')!.operations).toEqual([{ id: 'op-1' }]);
  });
  it.each<[string, Path, unknown]>([
    ['a field the model does not have', ['nope'], 'x'],
    ['the id', ['id'], 'agg-2'],
    ['a value of another type', ['operations'], 'x'],
    ['a list with an unknown field inside', ['operations'], [{ id: 'op-1', nope: 'x' }]],
    ['a piece that is not there', ['operations', 'op-9', 'name'], 'x'],
  ])('refuses %s and changes nothing', (_, path, value) => {
    const s = store(), before = s.toData();
    expect(() => set(s, 'aggregates', 'agg-1', path, value)).toThrow(CommandError);
    expect(s.toData()).toEqual(before);
  });
  it('does not delete what others use', () => {
    const s = ModelStore.from({ models: [{ id: 'm-1', name: 'M' }], aggregates: [{ id: 'agg-1', name: 'Order', modelId: 'm-1' }] });
    expect(() => applyAll(s, [{ kind: 'remove-element', type: 'models', id: 'm-1' }])).toThrow(/Order/);
  });
});

describe('references', () => {
  it.each([
    ['modelId', 'AggregateEntity', ['ModelEntity']], ['readModelId', 'ProjectionEntity', ['ReadModelEntity']],
    ['sourceAggregateId', 'ProjectionEntity', ['AggregateEntity']], ['homeAppId', 'UiAdapterEntity', ['UiAdapterEntity']],
    ['actorIds', 'UiEntity', ['RoleEntity']], ['dependsOnStepIds', 'WorkflowStepEntity', ['WorkflowStepEntity']],
    ['sourceFieldId', 'ModelMappingRuleEntity', ['ModelFieldEntity']], ['queryOperationId', 'UseCaseStepEntity', ['QueryOperationEntity']],
    ['externalUseCaseId', 'UseCaseStepEntity', ['ExternalSystemUseCaseEntity']],
    ['toIds', 'DecisionRuleEntity', ['BoundedContextEntity', 'ServiceEntity', 'ExternalSystemEntity']],
    ['supersedesDecisionIds', 'DecisionEntity', ['DecisionEntity']],
  ])('%s of %s points at %s', (field, from, to) => expect(targetsOf(field, from)).toEqual(to));

  it('every reference has something to be chosen from', () => {
    const vague = new Set<string>();
    const visit = (def: string, seen: Set<string>) => {
      if (seen.has(def)) return;
      seen.add(def);
      for (const f of fieldsOf(def)) {
        if ((f.kind === 'ref' || f.kind === 'refs') && !targetsOf(f.name, def).length) vague.add(`${def}.${f.name}`);
        if (f.of) visit(f.of, seen);
      }
    };
    const seen = new Set<string>();
    ROOT_TYPES.forEach((type) => visit(rootDef(type)!, seen));
    // these may point at anything: the picker offers the whole model
    expect([...vague].sort()).toMatchInlineSnapshot(`
      [
        "AccessPolicyEntity.appliesToId",
        "ArchimateRelationEntity.sourceId",
        "ArchimateRelationEntity.targetId",
        "DecisionRuleEntity.exceptIds",
        "ExternalApiOperationUseEntity.siteId",
        "ExternalSystemEntity.referencedRepositoryId",
        "GatewayBranchConditionEntity.targetId",
        "GatewayEntity.authOAuth2ClientId",
        "NoteEntity.targetIds",
        "ProjectEnvironmentConfigEntity.iamClientId",
        "ProxyOperationRouteEntity.targetSiteId",
        "RequirementEntity.resolvedByIds",
        "UiShellEntity.cdnSiteId",
        "ViewEntity.memberIds",
        "ViewEntity.seedId",
        "WorkflowGatewayEntity.sourceIds",
        "WorkflowGatewayEntity.targetIds",
      ]
    `);
  });

  it('finds pieces inside other elements, and offers them by name', () => {
    const s = ModelStore.from({
      models: [{ id: 'm-1', name: 'M', fields: [{ id: 'f-1', name: 'total' }] } as Element],
      aggregates: [{ id: 'agg-1', name: 'Order', operations: [{ id: 'op-1', name: 'confirm' }] } as Element],
    });
    expect(locate(s, 'op-1')).toMatchObject({ type: 'aggregates', rootId: 'agg-1', path: ['operations', 'op-1'], owner: 'Order' });
    expect(fieldAt('aggregates', ['operations', 'op-1', 'name'])?.kind).toBe('text');
    expect(valueAt(s.get('aggregates', 'agg-1'), ['operations', 'op-1', 'name'])).toBe('confirm');
    expect(candidates([...everything(s)], 'sourceFieldId', 'ModelMappingRuleEntity').map((c) => c.name)).toEqual(['total']);
  });
});
