import { describe, expect, it } from 'vitest';
import type { Scene } from '../../scene.js';
import { holders, viewPage } from '../view-page.js';
import { follow, route, type PageView } from '../viewer.js';

const line = (from: string, to: string, both = false) => ({ id: `${from}-${to}`, from, to, says: '', both });
const node = (id: string, parent?: string) => ({ id, name: id, kind: 'x', parent });
/** web → [sales: order → placed] → billing → ledger; mail → billing; order — note; alone. */
const view: PageView = {
  nodes: [node('web'), node('sales'), node('order', 'sales'), node('placed', 'sales'), node('billing'), node('ledger'), node('mail'), node('note'), node('alone')],
  edges: [line('web', 'order'), line('order', 'placed'), line('placed', 'billing'), line('billing', 'ledger'), line('ledger', 'billing'), line('mail', 'billing'), line('order', 'note', true)],
};
const names = (id: string, way: 'near' | 'before' | 'after') => [...follow(view, id, way).nodes].sort();

describe('following the lines of an exported view', () => {
  it('goes along the arrows, against them or one line away, also in circles', () => {
    expect(names('order', 'after')).toEqual(['billing', 'ledger', 'note', 'order', 'placed']);
    expect(names('billing', 'before')).toEqual(['billing', 'ledger', 'mail', 'note', 'order', 'placed', 'web']);
    expect(names('order', 'near')).toEqual(['note', 'order', 'placed', 'web']);
    expect(names('alone', 'after')).toEqual(['alone']);
    expect([...follow(view, 'mail', 'after').edges].sort()).toEqual(['billing-ledger', 'ledger-billing', 'mail-billing']);
  });

  it('starts from what a box holds too', () => {
    expect(names('sales', 'after')).toEqual(['billing', 'ledger', 'note', 'order', 'placed', 'sales']);
  });

  it('finds the shortest way, and says when the arrows do not go there', () => {
    expect(route(view, 'web', 'ledger')).toEqual({ way: 'after', nodes: ['web', 'order', 'placed', 'billing', 'ledger'], edges: ['web-order', 'order-placed', 'placed-billing', 'billing-ledger'] });
    expect(route(view, 'ledger', 'web')).toMatchObject({ way: 'before', nodes: ['ledger', 'billing', 'placed', 'order', 'web'] });
    expect(route(view, 'mail', 'web')).toMatchObject({ way: 'any', nodes: ['mail', 'billing', 'placed', 'order', 'web'] });
    expect(route(view, 'sales', 'billing')).toMatchObject({ nodes: ['placed', 'billing'] });
    expect(route(view, 'web', 'alone')).toBeNull();
  });
});

const box = (id: string, x: number, w: number) => ({ id, label: id, kind: 'k', x, y: 0, w, h: w });
const scene: Scene = {
  nodes: [box('outer', 0, 400), box('inner', 50, 200), box('leaf', 60, 50), box('</script><b>', 900, 50)],
  edges: [{ id: 'e', sourceId: 'leaf', targetId: 'outer', kind: 'flow', markerEnd: 'arrow' }, { id: 'u', sourceId: 'leaf', targetId: 'inner', kind: 'association' }, { id: 'gone', sourceId: 'leaf', targetId: 'other', kind: 'flow' }],
};

describe('the page of a view', () => {
  it('knows which box holds each one', () => {
    expect(Object.fromEntries(holders(scene.nodes))).toEqual({ inner: 'outer', leaf: 'inner' });
  });

  it('is one file that asks for nothing, and no name breaks it', () => {
    const page = viewPage('<svg/>\n', scene, { title: 'A <b> & "c"', kindOf: () => 'Kind', lineOf: (e) => e.kind, textOf: (id) => (id === 'leaf' ? 'Says </script>' : undefined) }, new Date(2026, 11, 29));
    expect(page).toContain('<title>A &#60;b&#62; &#38; &#34;c&#34;</title>');
    expect(page.match(/<\/script>/g)).toHaveLength(2);
    expect(page).toContain('December 29, 2026');
    expect(page).not.toMatch(/(src|href)=|\bimport\b.*from|fetch\(/);
    const { edges, nodes } = JSON.parse(/id="modux-view">(.*)<\/script>/.exec(page)![1]);
    expect(edges).toEqual([{ id: 'e', from: 'leaf', to: 'outer', says: 'flow' }, { id: 'u', from: 'leaf', to: 'inner', says: 'association', both: true }]);
    expect(nodes.find((n: { id: string }) => n.id === 'leaf')).toEqual({ id: 'leaf', name: 'leaf', kind: 'Kind', text: 'Says </script>', parent: 'inner' });
  });
});
