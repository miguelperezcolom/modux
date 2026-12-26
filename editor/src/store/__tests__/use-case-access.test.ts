import { describe, expect, it } from 'vitest';
import { apply, CommandError } from '../apply.js';
import { ModelStore } from '../store.js';
import { accessState, accessSuggestions } from '../use-case-access.js';

function setup(override: Record<string, unknown> = {}) {
  const store = new ModelStore();
  const field = { id: 'key', name: 'store', basicType: true, type: 'string', validations: [{ id: 'v', type: 'NotBlank' }] };
  store.put('models', { id: 'in', fields: [field, { ...field, name: 'tags', collection: true },
    { ...field, name: 'count', type: 'integer' }, { ...field, name: 'optional', validations: [] },
    { ...field, name: 'weak', validations: [{ type: 'NotNull' }] }] });
  store.put('useCases', { id: 'create', exposedAsRest: true, inputModelId: 'in', publicAccess: false, ...override });
  const read = () => store.get('useCases', 'create')!;
  const command = { kind: 'set-use-case-access', id: 'create', context: 'sales', permission: 'orders.create',
    scopeField: 'store', revision: accessState(store, read()).revision } as const;
  return { store, read, command };
}

describe('Modux Access rules', () => {
  it('protects a public endpoint atomically and offers the saved rule for reuse', () => {
    const { store, read, command } = setup({ publicAccess: true, restPath: '/orders' });
    expect(accessState(store, read()).fields).toEqual(['store']);
    apply(store, command);
    // The store omits default false flags when normalizing an element.
    expect(read().publicAccess ?? false).toBe(false);
    expect(read()).toMatchObject({ allowedScopes: ['modux-access:sales:orders.create:store'], restPath: '/orders' });
    expect(accessSuggestions(store)).toEqual([{ context: 'sales', permission: 'orders.create', scopeField: 'store' }]);
  });

  it.each([
    { allowedRoles: ['admin'] }, { allowedScopes: ['openid'] }, { allowedScopes: ['modux-access:sales:orders.create:store', 'other'] },
    { publicAccess: true, allowedScopes: ['modux-access:sales:orders.create:store'] },
    { allowedScopes: ['modux-access:sales:orders.create:'] }, { allowedScopes: 'unrecognized' },
    { exposedAsRest: false }, { policy: true },
  ])('preserves unsupported settings %j', settings => {
    const { store, read, command } = setup(settings);
    const original = JSON.stringify(read());
    expect(() => apply(store, command)).toThrow(CommandError);
    expect(JSON.stringify(read())).toBe(original);
  });

  it('rejects stale drafts and never falls back to global on missing or invalid fields', () => {
    const { store, read, command } = setup({ allowedScopes: ['modux-access:sales:orders.view:*'] });
    for (const patch of [{ scopeField: '' }, { scopeField: 'missing' }, { scopeField: 'count' },
      { scopeField: 'tags' }, { scopeField: 'weak' }, { context: 'Sales' }, { permission: 'orders:create' }])
      expect(() => apply(store, { ...command, ...patch })).toThrow(CommandError);
    expect(read().allowedScopes).toEqual(['modux-access:sales:orders.view:*']);
    store.patch('useCases', 'create', { allowedScopes: ['modux-access:sales:orders.cancel:*'] });
    expect(() => apply(store, command)).toThrow(CommandError);
    expect(read().allowedScopes).toEqual(['modux-access:sales:orders.cancel:*']);
  });
});
