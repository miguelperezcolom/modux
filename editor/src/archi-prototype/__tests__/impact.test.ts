import { describe, expect, it } from 'vitest';
import { ModelStore } from '../../store/store.js';
import { project } from '../../store/project.js';
import { impactOf, pathTo } from '../impact.js';

describe('model impact', () => {
  it('walks event delivery across an explicit topic and finds only linked scenarios', () => {
    const s = new ModelStore();
    s.put('domainEvents', { id: 'paid', name: 'Paid' });
    s.put('integrationEvents', { id: 'wire', name: 'OrderPaid', sourceDomainEventId: 'paid', topicName: 'payments' });
    s.put('subscriptions', { id: 'listen', topicName: 'payments', actions: [{ useCaseId: 'ship' }] });
    s.put('useCases', { id: 'ship', name: 'Ship', scenarios: [{ id: 'ok', name: 'Shipped' }] });
    s.put('useCases', { id: 'pay', name: 'Pay', scenarios: [
      { id: 'fact', then: [{ eventId: 'paid' }] }, { id: 'unrelated', when: { code: 'paid' } },
    ] });
    const m = project(s);
    const result = impactOf(m, 'paid')!;
    const ship = result.affected.find(x => x.element.id === 'ship')!;
    expect(pathTo(ship).map(x => x.element.id)).toEqual(['paid', 'wire', 'infra:topic:payments', 'listen', 'ship']);
    expect(ship.possible).toBe(false);
    expect(result.checks.map(x => x.scenario.id).sort()).toEqual(['fact', 'ok']);
    expect(impactOf(m, 'ship')!.affected).toEqual([]);
  });

  it('prefers a directed route over a sketch, stops at cycles and propagates uncertainty', () => {
    const m = project(new ModelStore());
    m.looseUseCases = ['a', 'b', 'c', 'd', 'e'].map(id => ({ id, name: id }));
    m.useCaseCalls = [['b', 'a'], ['c', 'b'], ['a', 'c'], ['e', 'd']].map(([sourceId, targetId]) => ({ sourceId, targetId }));
    m.archimateRelations = [
      { id: 'shortcut', sourceId: 'a', targetId: 'c', type: 'association' },
      { id: 'intent', sourceId: 'c', targetId: 'd', type: 'triggering', nature: 'intent' },
    ];
    const result = impactOf(m, 'a')!;
    expect(result.affected.map(x => [x.element.id, x.distance, x.possible])).toEqual([
      ['b', 1, false], ['c', 2, false], ['d', 3, true], ['e', 4, true],
    ]);
    expect(impactOf(m, 'missing')).toBeUndefined();
  });

  it('traces consumers of a contract without spreading through sibling membership', () => {
    const s = new ModelStore();
    s.put('models', { id: 'input', name: 'Command' });
    s.put('useCases', { id: 'pay', name: 'Pay', inputModelId: 'input', scenarios: [{ id: 'ok', requirementIds: ['r'] }] });
    s.put('useCases', { id: 'other', name: 'Other' });
    s.put('requirements', { id: 'r', name: 'Accept payment' });
    s.put('boundedContexts', { id: 'bc', name: 'Sales', useCaseIds: ['pay', 'other'] });
    const m = project(s);
    expect(impactOf(m, 'input')!.affected.map(x => [x.element.id, x.possible])).toEqual([['pay', false], ['bc', true]]);
    expect(impactOf(m, 'r')!.checks[0]).toMatchObject({ scenario: { id: 'ok' }, useCase: { id: 'pay' } });
    expect(impactOf(m, 'pay')!.affected.some(x => x.element.id === 'input')).toBe(false);
  });
});
