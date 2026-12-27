import { describe, expect, it } from 'vitest';
import { edgeLabelBox, freeFormRoutes, routeEdgesAroundNodes } from '../edge-routing.js';
import type { SceneNode } from '../scene.js';

const node = (id: string, x: number, y: number, w = 100, h = 60): SceneNode => ({
  id, x, y, w, h, label: id, kind: 'box',
});

/** Every segment implied by [S, ...bends, T] (centre-based) is horizontal or vertical. */
function assertOrthogonalThrough(S: { x: number; y: number }, bends: { x: number; y: number }[], T: { x: number; y: number }) {
  const pts = [S, ...bends, T];
  for (let i = 0; i < pts.length - 1; i++) {
    const h = Math.abs(pts[i].y - pts[i + 1].y) < 1e-6;
    const v = Math.abs(pts[i].x - pts[i + 1].x) < 1e-6;
    expect(h || v, `segment ${i} diagonal: ${JSON.stringify(pts)}`).toBe(true);
  }
}

describe('routeEdgesAroundNodes', () => {
  it('detours around an obstacle sitting on the straight line, orthogonally', () => {
    // A and C are level; B sits between them right on the a→c line.
    const scene = {
      nodes: [node('a', 0, 0), node('b', 300, 0), node('c', 600, 0)],
      edges: [{ id: 'a->c', sourceId: 'a', targetId: 'c', kind: 'rel' }],
    };
    const routed = routeEdgesAroundNodes(scene, {});
    const bends = routed.get('a->c');
    expect(bends, 'a->c should be re-routed around b').toBeTruthy();
    assertOrthogonalThrough({ x: 0, y: 0 }, bends!, { x: 600, y: 0 });
    // The detour must clear B's box (dodges above or below it).
    const clearsB = bends!.some((p) => Math.abs(p.y) > 30);
    expect(clearsB).toBe(true);
  });

  it('leaves a clean edge untouched (no obstacle between the nodes)', () => {
    const scene = {
      nodes: [node('a', 0, 0), node('c', 600, 0)],
      edges: [{ id: 'a->c', sourceId: 'a', targetId: 'c', kind: 'rel' }],
    };
    expect(routeEdgesAroundNodes(scene, {}).has('a->c')).toBe(false);
  });

  it('keeps a stored route that stays off the boxes', () => {
    const scene = {
      nodes: [node('a', 0, 0), node('b', 300, 0), node('c', 600, 0)],
      edges: [{ id: 'a->c', sourceId: 'a', targetId: 'c', kind: 'rel' }],
    };
    // A clean detour above B is respected (not re-routed).
    expect(routeEdgesAroundNodes(scene, { 'a->c': [{ x: 300, y: 200 }] }).has('a->c')).toBe(false);
  });

  it('respects a pinned-straight (empty) route even when it would cross a box', () => {
    const scene = {
      nodes: [node('a', 0, 0), node('b', 300, 0), node('c', 600, 0)],
      edges: [{ id: 'a->c', sourceId: 'a', targetId: 'c', kind: 'rel' }],
    };
    expect(routeEdgesAroundNodes(scene, { 'a->c': [] }).has('a->c')).toBe(false);
  });

  it('re-routes a STORED route that runs over a box (stale / orphaned by a move)', () => {
    const scene = {
      nodes: [node('a', 0, 0), node('b', 300, 0), node('c', 600, 0)],
      edges: [{ id: 'a->c', sourceId: 'a', targetId: 'c', kind: 'rel' }],
    };
    // Stored bends that plough straight through B: must be replaced with a route
    // that clears it.
    const routed = routeEdgesAroundNodes(scene, { 'a->c': [{ x: 300, y: 0 }] });
    const bends = routed.get('a->c');
    expect(bends, 'stale crossing route should be re-routed').toBeTruthy();
    assertOrthogonalThrough({ x: 0, y: 0 }, bends!, { x: 600, y: 0 });
    expect(bends!.some((p) => Math.abs(p.y) > 30)).toBe(true);
  });

  it('does not treat the edge\'s own endpoints as obstacles', () => {
    const scene = {
      nodes: [node('a', 0, 0), node('b', 600, 0)],
      edges: [{ id: 'a->b', sourceId: 'a', targetId: 'b', kind: 'rel' }],
    };
    expect(routeEdgesAroundNodes(scene, {}).has('a->b')).toBe(false);
  });
});

describe('free-form routing', () => {
  it('avoids a box on a diagonal and never rewrites hand-placed bends', () => {
    const scene = {
      nodes: [node('a', 0, 0), node('b', 450, 160), node('c', 900, 320)],
      edges: [{ id: 'ac', sourceId: 'a', targetId: 'c' }],
    };
    expect(freeFormRoutes(scene, {}).ac.length).toBeGreaterThan(0);
    const manual = { ac: [{ x: 0, y: 460 }] };
    expect(freeFormRoutes(scene, manual)).toBe(manual);
    expect(freeFormRoutes(scene, { ac: [] })).toEqual({ ac: [] });
  });

  it('keeps captions off their endpoints even when the gap is too narrow', () => {
    const boxes = [node('a', 0, 0), node('b', 120, 0)];
    const points = [{ x: 50, y: 0 }, { x: 70, y: 0 }];
    const first = edgeLabelBox(points, 42, boxes);
    expect(Math.abs(first.y)).toBeGreaterThanOrEqual(30 + first.h / 2);
    const other = edgeLabelBox(points, 38, [...boxes, first]);
    expect(Math.abs(other.y - first.y)).toBeGreaterThanOrEqual(first.h);
  });
});
