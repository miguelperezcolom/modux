import { describe, expect, it } from 'vitest';
import type { ModuxModel } from '../../model.js';
import { effectOf } from '../connect-effect.js';
import { insideOf, levelBoxes, levelViewId, nextPieces, pathOf, subjectOf, viewsOf } from '../levels.js';
import { besideOthers, growDown, heldBy, landing, makeRoom, onlyDrawnIn, spotInside, type PlacedBox, type Where } from '../placement.js';

// a system with a service that deploys one context, and a second context that nobody holds
const model = {
  externalSystems: [], relations: [],
  systems: [{ id: 'sys', name: 'Greetings' }],
  services: [{ id: 'svc', name: 'Greeter', moduleIds: ['ctx-main'] }],
  modules: [{ id: 'ctx-main', name: 'main', boundedContextId: 'ctx' }],
  boundedContexts: [
    { id: 'ctx', name: 'Welcome', parentSystemId: 'sys', useCases: [{ id: 'greet', name: 'Greet' }], aggregates: [] },
    { id: 'loose', name: 'Loose', useCases: [], aggregates: [] },
  ],
} as unknown as ModuxModel;
const KINDS: Record<string, string> = { sys: 'system', svc: 'deployment', ctx: 'component', loose: 'component', greet: 'usecase', req: 'am:Requirement' };
const boxes: PlacedBox[] = [
  { id: 'sys', x: 0, y: 0, w: 400, h: 300 },
  { id: 'svc', x: 0, y: 10, w: 300, h: 200 },
  { id: 'ctx', x: 0, y: 20, w: 200, h: 120 },
];
const where = (b = boxes): Where => ({ model, boxes: b, kindOf: (id) => KINDS[id], labelOf: (id) => id });

describe('what a drop means', () => {
  it('a new context in a service in a system is deployed in one and part of the other', () => {
    expect(landing(where(boxes.slice(0, 2)), { kind: 'component' }, 0, 0).ties.map((t) => `${t.how} ${t.id}`).sort()).toEqual(['deployed svc', 'part sys']);
  });
  it('says what is already so, and does not repeat it', () => {
    expect(landing(where(), { id: 'ctx', kind: 'component' }, 0, 20).ties.every((t) => t.now)).toBe(true);
    expect(landing(where(), { id: 'greet', kind: 'usecase', scoped: true, ownerId: 'ctx' }, 0, 20).ties).toMatchObject([{ how: 'belongs', id: 'ctx', now: true }]);
  });
  it('a service or a requirement on a system is only drawn there', () => {
    expect(landing(where(boxes.slice(0, 1)), { kind: 'deployment' }, 0, 0)).toMatchObject({ ties: [], over: { id: 'sys' } });
    expect(landing(where(), { kind: 'am:Requirement' }, 0, 20)).toMatchObject({ ties: [], over: { id: 'ctx' } });
  });
  it('tells belonging from overlapping', () => {
    const stray = [...boxes, { id: 'loose', x: 0, y: 70, w: 60, h: 30 }];
    expect(onlyDrawnIn(where(stray), { id: 'loose', kind: 'component' })?.id).toBe('sys');
    expect(onlyDrawnIn(where(), { id: 'ctx', kind: 'component' })).toBeUndefined();
  });
});

describe('room', () => {
  const inside = (a: PlacedBox, b: PlacedBox) => a.x - a.w / 2 >= b.x - b.w / 2 && a.x + a.w / 2 <= b.x + b.w / 2 && a.y - a.h / 2 >= b.y - b.h / 2 + 30 && a.y + a.h / 2 <= b.y + b.h / 2;
  const by = (list: PlacedBox[], id: string) => list.find((b) => b.id === id)!;
  it('a service as large as its system leaves the border and the title of the system in sight, and covers nobody', () => {
    const before = [{ id: 'sys', x: 0, y: 0, w: 260, h: 160 }, { id: 'req', x: 210, y: 0, w: 120, h: 60 }, { id: 'svc', x: 0, y: 0, w: 260, h: 160 }];
    const after = makeRoom(before, 'svc', 'sys', (id) => KINDS[id]);
    expect(inside(by(after, 'svc'), by(after, 'sys'))).toBe(true);
    const sys = by(after, 'sys'), req = by(after, 'req');
    expect(req.x - req.w / 2).toBeGreaterThanOrEqual(sys.x + sys.w / 2);
  });
  it('what is around it grows as well', () => {
    const after = makeRoom([...boxes.slice(0, 2), { id: 'ctx', x: 0, y: 0, w: 380, h: 280 }], 'ctx', 'svc', (id) => KINDS[id]);
    expect(inside(by(after, 'ctx'), by(after, 'svc'))).toBe(true);
    expect(inside(by(after, 'svc'), by(after, 'sys'))).toBe(true);
  });
  it('a new box dropped on a loose piece goes beside it; on another box it stays', () => {
    const list = [{ id: 'sys', x: 0, y: 0, w: 260, h: 160 }, { id: 'req', x: -40, y: -10, w: 120, h: 55 }, { id: 'svc', x: 0, y: 0, w: 240, h: 150 }];
    const after = makeRoom(besideOthers(list, 'svc', 'sys', (id) => KINDS[id]), 'svc', 'sys', (id) => KINDS[id]);
    const svc = by(after, 'svc'), req = by(after, 'req');
    expect(inside(svc, by(after, 'sys')) && inside(req, by(after, 'sys'))).toBe(true);
    expect(Math.abs(svc.y - req.y) >= (svc.h + req.h) / 2 || Math.abs(svc.x - req.x) >= (svc.w + req.w) / 2).toBe(true);
    const boxed = [list[0], { ...list[1], id: 'ctx' }, list[2]];
    expect(besideOthers(boxed, 'svc', 'sys', (id) => KINDS[id])).toEqual(boxed);
  });
  it('a piece created without pointing does not fall on another', () => {
    let list: PlacedBox[] = [by(boxes, 'ctx')];
    for (const id of ['a', 'b', 'c']) {
      const at = spotInside(list, 'ctx', 120, 55);
      list = [...growDown(list, 'ctx', at.y + 55 / 2), { id, ...at, w: 120, h: 55 }];
    }
    const [ctx, ...rest] = list;
    expect(rest.every((x) => inside(x, ctx))).toBe(true);
    expect(rest.every((x) => rest.every((y) => x === y || Math.abs(x.x - y.x) >= 120 || Math.abs(x.y - y.y) >= 55))).toBe(true);
    expect(heldBy(list, 'ctx')).toHaveLength(3);
  });
});

describe('levels', () => {
  it('goes from the outside in', () => {
    expect(pathOf(model, 'greet')).toEqual(['sys', 'svc', 'ctx', 'greet']);
    expect([insideOf(model, 'sys'), insideOf(model, 'svc'), insideOf(model, 'ctx')]).toEqual([['svc'], ['ctx'], ['greet']]);
  });
  it('finds the view of a level, and before making one offers those that already draw it', () => {
    const doc = (viewId: string, memberIds: string[]) => ({ viewId, name: viewId, memberIds, path: viewId }) as never;
    const views = [doc('all', ['ctx']), doc('other', ['req'])];
    expect(viewsOf(model, 'svc', views)).toMatchObject({ own: undefined, others: [{ viewId: 'all' }] });
    expect(viewsOf(model, 'svc', [...views, doc(levelViewId('svc'), [])]).own).toMatchObject({ viewId: 'in-svc' });
    expect([subjectOf(model, 'in-svc'), subjectOf(model, 'in-gone'), subjectOf(model, 'all')]).toEqual(['svc', undefined, undefined]);
  });
  it('a new one has what is inside, within its box', () => {
    const made = levelBoxes(model, 'sys', () => ({ w: 150, h: 70 })), ids = made.map((b) => b.id);
    expect(ids).toEqual(expect.arrayContaining(['sys', 'svc', 'ctx']));
    expect(heldBy(made, 'sys').map((b) => b.id)).toEqual(expect.arrayContaining(['svc', 'ctx']));
  });
  it('a service that has no contexts yet comes along when it is drawn inside', () => {
    const bare = { ...model, services: [...model.services!, { id: 'new', name: 'New', moduleIds: [] }] } as unknown as ModuxModel;
    const made = levelBoxes(bare, 'sys', () => ({ w: 150, h: 70 }), ['new']);
    expect(heldBy(made, 'sys').map((b) => b.id)).toEqual(expect.arrayContaining(['svc', 'new']));
  });
  it('the palette starts with what comes next', () => {
    expect(nextPieces(undefined, undefined, []).kinds).toContain('system');
    expect(nextPieces('component', undefined, ['system']).kinds).toContain('usecase');
  });
});

it('who may do something is told apart from what is only drawn', () => {
  expect(effectOf([{ kind: 'add-actor-use' }] as never)).toBe('access');
  expect(effectOf([{ kind: 'add-archimate-relation' }] as never)).toBe('drawing');
  expect(effectOf([{ kind: 'set-element-context' }] as never)).toBe('model');
});
