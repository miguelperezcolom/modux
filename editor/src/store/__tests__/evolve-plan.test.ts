import { describe, expect, it } from 'vitest';
import { evolvePlan } from '../evolve-plan.js';
import { ModelStore } from '../store.js';

describe('evolution planning', () => {
  it('keeps presentation local and asks for rule regressions even without recorded scenarios', () => {
    const s = ModelStore.from({ pages: [{ id: 'page', name: 'Sensitive contract' }],
      useCases: [{ id: 'pay', description: 'external REST service accesses PII' }, { id: 'other', exposedAsRest: true }],
      boundedContexts: [{ id: 'bc', useCaseIds: ['pay', 'other'] }] });
    const ui = evolvePlan(s, 'page', 'presentation');
    expect(ui.level).toBe('LOCAL');
    expect(ui.checks).toEqual(['validate', 'generate', 'visual']);
    const rule = evolvePlan(s, 'pay', 'rule');
    expect(rule.level).toBe('LOCAL');
    expect(rule.checks).toEqual(expect.arrayContaining(['invariants', 'scenarios']));
    expect(rule.affected.map(a => a.id)).not.toContain('other');
    expect(rule.scenarios).toEqual([]);
    expect(s.changes()).toEqual({ written: [], deleted: [] });
  });

  it('follows recursive model references and mixins for both requests and aggregate state', () => {
    const s = ModelStore.from({
      models: [{ id: 'root', fields: [{ id: 'contact', modelId: 'details' }] },
        { id: 'details', mixinModelIds: ['shared'], fields: [{ id: 'parent', modelId: 'root' }] },
        { id: 'shared', fields: [{ id: 'phone', piiClassification: 'PII' }] }],
      useCases: [{ id: 'pay', inputModelId: 'root' }],
      aggregates: [{ id: 'account', modelId: 'root' }],
    });
    for (const id of ['pay', 'account', 'contact']) {
      expect(evolvePlan(s, id, 'rule').checks).toContain('permissions');
    }
    expect(evolvePlan(s, 'account', 'rule').checks).toContain('migration');
  });

  it('checks personal data on entities, value objects, read models and request payloads', () => {
    const s = ModelStore.from({
      models: [{ id: 'm', fields: [{ id: 'email', piiClassification: 'PII' }] }],
      entities: [{ id: 'e', modelId: 'm' }], valueObjects: [{ id: 'vo', modelId: 'm' }],
      readModels: [{ id: 'rm', modelId: 'm' }], projections: [{ id: 'p', readModelId: 'rm' }],
      apis: [{ id: 'api', operations: [{ id: 'op', requestModelId: 'm' }] }],
      requirements: [{ id: 'r', resolvedByIds: ['send'] }], useCases: [{ id: 'send', inputModelId: 'm' }],
    });
    for (const id of ['e', 'vo', 'rm', 'p', 'op', 'api', 'r']) {
      expect(evolvePlan(s, id, 'rule').checks, id).toContain('permissions');
    }
  });

  it('lists every implementation of a requirement and detects shared ownership', () => {
    const s = ModelStore.from({
      boundedContexts: [{ id: 'one', useCaseIds: ['a'] }, { id: 'two', useCaseIds: ['b'] }],
      requirements: [{ id: 'r', resolvedByIds: ['a', 'b'] }], useCases: [{ id: 'a' }, { id: 'b' }],
    });
    const plan = evolvePlan(s, 'r', 'rule');
    expect(plan.affected.map(a => a.id)).toEqual(['a', 'b']);
    expect(plan.reasons).toContain('scope');
  });

  it('includes the API and every regression case of an implementation without changing proof links', () => {
    const s = ModelStore.from({
      requirements: [{ id: 'r', resolvedByIds: ['refund'] }],
      useCases: [{ id: 'refund', scenarios: [{ id: 'a', requirementIds: ['r'] }, { id: 'b' }] },
        { id: 'other', scenarios: [{ id: 'c' }] }],
      apis: [{ id: 'api', operations: [{ id: 'op', targetUseCaseId: 'refund' }] }],
    });
    const plan = evolvePlan(s, 'r', 'presentation');
    expect(plan.level).toBe('CRITICAL');
    expect(plan.checks).toContain('contracts');
    expect(plan.affected.map(a => a.id)).toEqual(['refund', 'op', 'api']);
    expect(plan.scenarios.map(x => x.id)).toEqual(['a', 'b']);
    expect(s.all('useCases')[0].scenarios).toEqual([{ id: 'a', requirementIds: ['r'] }, { id: 'b' }]);
  });

  it('escalates declared intent without claiming a deployed change', () => {
    const s = ModelStore.from({ useCases: [{ id: 'work' }] });
    expect(evolvePlan(s, 'work', 'data')).toMatchObject({ level: 'COORDINATED', reasons: ['intent', 'data'] });
    for (const [intent, check] of [['contract', 'contracts'], ['architecture', 'architecture'],
      ['sensitive', 'permissions']] as const) {
      const plan = evolvePlan(s, 'work', intent);
      expect(plan.level).toBe('CRITICAL');
      expect(plan.checks).toEqual(expect.arrayContaining([check, 'approval', 'rollback', 'documentation']));
    }
  });

  it('distinguishes drawn links from modelled contracts and excludes unrelated decisions', () => {
    const s = ModelStore.from({
      useCases: [{ id: 'pay', decisionIds: ['old'], scenarios: [{ id: 'ok', requirementIds: ['r'] }] }],
      requirements: [{ id: 'r' }, { id: 'other' }],
      functionalAnalyses: [{ id: 'af', name: 'Orders', requirementIds: ['r'] },
        { id: 'af2', useCaseIds: ['pay'] }, { id: 'outside', requirementIds: ['other'] }],
      hlas: [{ id: 'h', analysisIds: ['af'], decisionIds: ['adr', 'missing'] }, { id: 'other-h', analysisIds: ['outside'] }],
      decisions: [{ id: 'old', name: 'Charge' }, { id: 'adr', name: 'Money' }, { id: 'outside-adr' }],
      apis: [{ id: 'api', name: 'Pay' }],
      archimateRelations: [{ id: 'sketch', sourceId: 'pay', targetId: 'api', type: 'association' }],
    });
    const plan = evolvePlan(s, 'pay', 'rule');
    expect(plan.affected).toMatchObject([{ id: 'api', possible: true, distance: 1 }]);
    expect(plan.level).toBe('COORDINATED');
    expect(plan.reasons).toContain('uncertain');
    expect(plan.reasons).not.toContain('contract');
    expect(plan.scenarios).toEqual([{ id: 'ok', ownerId: 'pay', name: 'ok' }]);
    expect(plan.analyses.map(a => a.id)).toEqual(['af', 'af2']);
    expect(plan.designs).toEqual([{ id: 'h', name: 'h' }]);
    expect(plan.decisions).toEqual([{ id: 'adr', name: 'Money' }, { id: 'old', name: 'Charge' }]);
    s.put('apis', { id: 'api', operations: [{ id: 'op', targetUseCaseId: 'pay' }] });
    const bound = evolvePlan(s, 'pay', 'rule');
    expect(bound.level).toBe('CRITICAL');
    expect(bound.checks).toContain('contracts');
    expect(bound.affected.find(a => a.id === 'api')?.possible).toBe(false);
  });

  it('recognises sensitive fields and cross-context use, even for an understated intent', () => {
    const s = ModelStore.from({
      models: [{ id: 'input', fields: [{ id: 'contact', piiClassification: 'PII' }] }],
      useCases: [{ id: 'a', inputModelId: 'input' }, { id: 'b', inputModelId: 'input' }],
      boundedContexts: [{ id: 'x', useCaseIds: ['a'] }, { id: 'y', useCaseIds: ['b'] }],
      documents: [{ id: 'terms', modelId: 'input' }],
    });
    expect(evolvePlan(s, 'a', 'rule').checks).toContain('permissions');
    const plan = evolvePlan(s, 'contact', 'presentation');
    expect(plan.level).toBe('CRITICAL');
    expect(plan.reasons).toEqual(expect.arrayContaining(['data', 'scope', 'security']));
    expect(plan.checks).toEqual(expect.arrayContaining(['migration', 'permissions', 'architecture']));
    expect(plan.affected.some(a => a.kind === 'document' && a.id === 'terms')).toBe(true);
  });

  it('uses explicit use-case access and exposure, preserving order across store reloads', () => {
    const uses = [{ id: 'z', exposedAsGrpc: true, inputModelId: 'input' },
      { id: 'a', approvalRoleId: 'lead', inputModelId: 'input' }];
    const plan = () => evolvePlan(ModelStore.from({ models: [{ id: 'input' }], useCases: uses }), 'input', 'rule');
    const before = plan();
    expect(before.reasons).toEqual(expect.arrayContaining(['contract', 'security']));
    uses.reverse();
    expect(plan()).toEqual(before);
  });

  it('uses exact ADR target identifiers without reading prose or matching prefixes', () => {
    const s = ModelStore.from({
      pages: [{ id: 'list', name: 'Renamed' }],
      decisions: [{ id: 'linked', source: 'modux:target:list' },
        { id: 'other', source: 'modux:target:listing' }, { id: 'prose', rationale: 'Target: list · Renamed' }],
    });
    expect(evolvePlan(s, 'list', 'presentation').decisions.map(d => d.id)).toEqual(['linked']);
  });

  it('rejects missing and ambiguous IDs including nested pieces and synthetic infrastructure', () => {
    const s = ModelStore.from({ models: [{ id: 'a', fields: [{ id: 'f' }] }, { id: 'b', fields: [{ id: 'f' }] }],
      useCases: [{ id: 'a' }], services: [{ id: 'service', database: 'demo' }] });
    for (const id of ['absent', 'a', 'f']) expect(() => evolvePlan(s, id, 'rule')).toThrow();
    expect(evolvePlan(s, 'infra:database:demo', 'data').checks).toContain('migration');
    s.put('models', { id: 'infra:database:demo' });
    expect(() => evolvePlan(s, 'infra:database:demo', 'data')).toThrow();
  });
});
