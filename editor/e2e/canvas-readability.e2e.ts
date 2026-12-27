import { expect, it } from 'vitest';
import { Browsing } from './editor.js';

it('reopens a crowded view with visible trace links, detours and labels, reserving room for the minimap', async () => {
  const b = await Browsing.start();
  try {
    const editor = await b.open({ width: 1400, height: 849 });
    const page = editor.page;
    await page.evaluate(() => {
      const cat = {
        'useCases/cancel.yaml': { id: 'cancel', name: 'Cancel', inputModelId: 'command', outputModelId: 'result' },
        'models/command.yaml': { id: 'command', name: 'CancelServiceInput' },
        'models/result.yaml': { id: 'result', name: 'CancelServiceOutput' },
        'models/block.yaml': { id: 'block', name: 'ConfirmServiceInput' },
        'requirements/refund.yaml': { id: 'refund', name: 'Refund once', resolvedByIds: ['cancel'] },
      };
      localStorage.setItem('archi-harness-catalog', JSON.stringify(
        Object.fromEntries(Object.entries(cat).map(([k, v]) => [k, JSON.stringify(v)]))));
      const nodes = { cancel: { x: 100, y: 120 }, block: { x: 500, y: 120 }, command: { x: 900, y: 120 },
        result: { x: 240, y: 120 }, refund: { x: 900, y: 560 } };
      localStorage.setItem('archi-harness-view', JSON.stringify({
        viewId: 'booking', memberIds: Object.keys(nodes), geometry: { nodes, edges: {} },
      }));
    });
    await page.reload();
    const canvas = page.locator('.canvas-wrap modux-canvas');
    await canvas.locator('.minimap').waitFor();
    expect(await canvas.locator('g[data-edge-ink="resolves:cancel->refund"]').count()).toBe(1);
    expect(await canvas.locator('g[data-edge-ink] text').count()).toBe(2);
    const overlaps = () => canvas.evaluate(c => {
      const root = c.shadowRoot!;
      const boxes = [...root.querySelectorAll('g[data-node-id]')].map(n => n.getBoundingClientRect());
      const obstacles = [...root.querySelectorAll('.minimap, g[data-edge-ink] text')].map(e => e.getBoundingClientRect());
      return boxes.some(a => obstacles.some(b =>
        a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top));
    });
    expect(await overlaps()).toBe(false);
    await page.getByTitle('Hide minimap', { exact: true }).click();
    await canvas.locator('.minimap').waitFor({ state: 'hidden' });
    await page.getByTitle('Show minimap', { exact: true }).click();
    await canvas.locator('.minimap').waitFor();
    expect(await overlaps()).toBe(false);
    // A fit requested while a tab is still too narrow should wait for useful space.
    const scale = () => canvas.locator('svg.main g.viewport').evaluate(el => new DOMMatrix(getComputedStyle(el).transform).a);
    await page.evaluate(() => new Promise(resolve => requestAnimationFrame(resolve)));
    const fitted = await scale();
    await canvas.evaluate(el => (el as import('../src/modux-canvas.js').ModuxCanvas).zoomBy(1.5));
    const zoomed = await scale();
    expect(zoomed).not.toEqual(fitted);
    await canvas.evaluate(el => {
      el.style.width = '52px';
      (el as import('../src/modux-canvas.js').ModuxCanvas).fit();
    });
    expect(await scale()).toEqual(zoomed);
    await canvas.evaluate(el => el.style.removeProperty('width'));
    await expect.poll(scale).toBeCloseTo(fitted, 3);
    expect(await overlaps()).toBe(false);
    expect(editor.errors).toEqual([]);
  } finally { await b.stop(); }
});

it('lays out eight unplaced requirement pairs and keeps manual positions and bends after saving', async () => {
  const b = await Browsing.start();
  try {
    const editor = await b.open({ width: 1400, height: 849 });
    const page = editor.page;
    await page.evaluate(() => {
      const cat: Record<string, string> = {};
      const memberIds: string[] = [];
      for (let i = 0; i < 8; i++) {
        const id = 'u' + i;
        cat['useCases/' + id + '.yaml'] = JSON.stringify({ id, name: 'Process' + i });
        cat['requirements/r' + i + '.yaml'] = JSON.stringify({
          id: 'r' + i, name: 'Requirement ' + i, resolvedByIds: i === 1 ? [id, 'u0'] : [id],
        });
        memberIds.push('r' + i, id);
      }
      localStorage.setItem('archi-harness-catalog', JSON.stringify(cat));
      localStorage.setItem('archi-harness-view', JSON.stringify({ viewId: 'analysis', memberIds }));
    });
    await page.reload();
    const canvas = page.locator('.canvas-wrap modux-canvas');
    await expect.poll(() => canvas.locator('g[data-edge-ink]').count()).toBe(9);
    const x = async (id: string) => (await canvas.locator('g[data-node-id="' + id + '"]').boundingBox())!.x;
    for (let i = 0; i < 8; i++) expect(await x('u' + i)).toBeLessThan(await x('r' + i));
    // Exercise the same canvas event contract as a bend drag. No other edit marks the host dirty.
    const manual = { id: 'resolves:u0->r0', points: [{ x: 120, y: -70 }] };
    await canvas.evaluate((el, detail) => el.dispatchEvent(new CustomEvent('edge-points-changed',
      { bubbles: true, composed: true, detail })), manual);
    await editor.system();
    const saved = await editor.view() as unknown as { geometry: { nodes: Record<string, unknown>; edges: Record<string, unknown> } };
    expect(saved.geometry.edges).toEqual({ [manual.id]: manual.points });
    await page.reload();
    await expect.poll(() => canvas.locator('g[data-edge-ink]').count()).toBe(9);
    const restored = await canvas.evaluate(el => {
      const { scene, edgePoints } = el as import('../src/modux-canvas.js').ModuxCanvas;
      return { positions: Object.fromEntries(scene.nodes.map(({id,x,y}) => [id, { x,y }])), edgePoints };
    });
    expect(restored.positions).toEqual(saved.geometry.nodes);
    expect(restored.edgePoints[manual.id]).toEqual(manual.points);
    expect(editor.errors).toEqual([]);
  } finally { await b.stop(); }
});
