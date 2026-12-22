import { expect, it } from 'vitest';
import { ModelStore } from '../store.js';
import { whereUsed } from '../where-used.js';

it('says who names an element and what it names, with the piece and the field', () => {
  const s = new ModelStore();
  s.put('boundedContexts', { id: 'bc', name: 'Greetings', useCaseIds: ['greet'] } as never);
  s.put('models', { id: 'in', name: 'Request', fields: [{ id: 'f', name: 'name' }] } as never);
  s.put('modelMappings', { id: 'map', name: 'ToAnswer', sourceModelId: 'in', rules: [{ id: 'r', sourceFieldId: 'f' }] } as never);
  s.put('useCases', { id: 'greet', name: 'Greet', inputModelId: 'in', steps: [{ id: 's1', name: 'translate', modelMappingId: 'map' }] } as never);

  expect(whereUsed(s, 'greet')).toEqual({
    usedBy: [{ type: 'boundedContexts', id: 'bc', name: 'Greetings', piece: undefined, field: 'useCaseIds' }],
    uses: [{ type: 'models', id: 'in', name: 'Request', field: 'inputModelId' }, { type: 'modelMappings', id: 'map', name: 'ToAnswer', field: 'modelMappingId' }],
  });
  expect(whereUsed(s, 'map').usedBy).toEqual([{ type: 'useCases', id: 'greet', name: 'Greet', piece: 'translate', field: 'modelMappingId' }]);
  // a piece is used too, and its own element does not count as somebody else
  expect(whereUsed(s, 'f').usedBy).toEqual([{ type: 'modelMappings', id: 'map', name: 'ToAnswer', piece: 'r', field: 'sourceFieldId' }]);
});
