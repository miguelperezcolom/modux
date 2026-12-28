import { expect, it } from 'vitest';
import { targetsOf } from '../../store/schema.js';
import { requirementsIn } from '../requirements-panel.js';

it('a pasted document is a requirement per line, with its code apart', () => {
  expect(requirementsIn('- **RF-01.** El encargado presta\n\nRNF-02: Dice el motivo\nREQ 3.1 - Buscar\nSolo se presta lo disponible\nISO 27001 is met')).toEqual([
    { code: 'RF-01', name: 'El encargado presta' }, { code: 'RNF-02', name: 'Dice el motivo', kind: 'NON_FUNCTIONAL' }, { code: 'REQ 3.1', name: 'Buscar' },
    { name: 'Solo se presta lo disponible' }, { name: 'ISO 27001 is met' },
  ]);
});

it('a field and a menu entry may point at a code table', () => {
  expect(targetsOf('referenceAggregateId', 'ModelFieldEntity')).toEqual(['AggregateEntity', 'CodeTableEntity']);
  expect(targetsOf('aggregateId', 'UiMenuItemEntity')).toContain('CodeTableEntity');
  expect(targetsOf('aggregateId', 'UseCaseStepEntity')).toEqual(['AggregateEntity']);
});
