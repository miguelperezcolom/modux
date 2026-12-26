import { describe, expect, it } from 'vitest';
import { apply } from '../apply.js';
import { ModelStore } from '../store.js';

const run = (s: ModelStore, command: Record<string, unknown>) => apply(s, command as never);

describe('shells, addresses, domains and tables', () => {
  it('keeps the records of a domain by their place', () => {
    const s = ModelStore.from({});
    run(s, { kind: 'add-domain', id: 'd', name: 'acme.com' });
    run(s, { kind: 'add-domain-record', id: 'd' });
    run(s, { kind: 'add-domain-record', id: 'd', name: 'mail', type: 'A', value: '1.2.3.4' });
    run(s, { kind: 'set-domain-record', id: 'd', index: 0, value: 'v=spf1 -all' });
    expect(s.get('domains', 'd')?.records).toEqual([{ name: '@', type: 'TXT', value: 'v=spf1 -all' }, { name: 'mail', type: 'A', value: '1.2.3.4' }]);
    run(s, { kind: 'remove-domain-record', id: 'd', index: 0 });
    expect(s.get('domains', 'd')?.records).toHaveLength(1);
    run(s, { kind: 'set-domain-provider', id: 'd', provider: 'HETZNER' });
    expect(s.get('domains', 'd')?.provider).toBe('HETZNER');
  });
  it('changes only what a shell edit names', () => {
    const s = ModelStore.from({ services: [{ id: 'svc', name: 'x' }] });
    run(s, { kind: 'add-ui-shell', id: 's', name: 'Front' });
    run(s, { kind: 'set-ui-shell', id: 's', url: 'https://a.com' });
    run(s, { kind: 'add-ui-shell-service', id: 's', targetId: 'svc' });
    expect(s.get('uiShells', 's')).toMatchObject({ title: 'Front', url: 'https://a.com', serviceIds: ['svc'] });
    expect(() => run(s, { kind: 'add-ui-shell-service', id: 's', targetId: 'nope' })).toThrow();
  });
  it('moves a document, an app and an interface between contexts', () => {
    const s = ModelStore.from({
      boundedContexts: [{ id: 'a', name: 'A', uiAdapterIds: ['app'] }, { id: 'b', name: 'B' }],
      documents: [{ id: 'doc', name: 'D', ownerBoundedContextId: 'a' }], uiAdapters: [{ id: 'app', name: 'App' }], uis: [{ id: 'ui', name: 'U' }],
    });
    for (const [type, id] of [['documents', 'doc'], ['uiAdapters', 'app'], ['uis', 'ui']]) run(s, { kind: 'set-element-context', type, id, boundedContextId: 'b' });
    expect(s.get('documents', 'doc')?.ownerBoundedContextId).toBe('b');
    expect(s.get('uis', 'ui')?.boundedContextId).toBe('b');
    expect([s.get('boundedContexts', 'a')?.uiAdapterIds ?? [], s.get('boundedContexts', 'b')?.uiAdapterIds]).toEqual([[], ['app']]);
  });
  it('renames a menu entry inside a submenu', () => {
    const s = ModelStore.from({ uiAdapters: [{ id: 'app', name: 'A', menuItems: [{ id: 'x', label: 'X', children: [{ id: 'y', label: 'Y' }] }] }] });
    run(s, { kind: 'rename-menu-item', appId: 'app', itemId: 'y', name: 'Z' });
    expect(s.get('uiAdapters', 'app')?.menuItems).toEqual([{ id: 'x', label: 'X', children: [{ id: 'y', label: 'Z' }] }]);
  });
  it('changes and removes the relation between two contexts by its ends', () => {
    const s = ModelStore.from({ contextMapRelations: [{ id: 'named-by-hand', sourceBoundedContextId: 'a', targetBoundedContextId: 'b', type: 'PARTNERSHIP' }] });
    run(s, { kind: 'set-relation-type', sourceId: 'a', targetId: 'b', type: 'CUSTOMER_SUPPLIER' });
    expect(s.get('contextMapRelations', 'named-by-hand')?.type).toBe('CUSTOMER_SUPPLIER');
    run(s, { kind: 'remove-relation', sourceId: 'a', targetId: 'b' });
    expect(s.all('contextMapRelations')).toEqual([]);
  });
});
