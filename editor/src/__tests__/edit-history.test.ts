import { describe, expect, it } from 'vitest';
import { EditHistory, UndoConflict } from '../host/edit-history.js';
import { applyAll } from '../store/apply.js';
import { ModelStore } from '../store/store.js';

type View = { members: string[] };

/** A host in miniature: the same calls `modux-archi-ide` makes, without a DOM. */
function host() {
  let clock = 0;
  const store = ModelStore.from({
    boundedContexts: [{ id: 'bc', name: 'Sales' }, { id: 'other', name: 'Other' }],
  });
  const history = new EditHistory<View>(() => clock);
  const h = {
    store, history, view: { members: ['bc'] } as View,
    tick: async (ms = 5000) => { await Promise.resolve(); clock += ms; },
    command(command: Record<string, unknown>, key?: string) {
      const step = history.step(h.view, key);
      history.record(step, store, () => applyAll(store, [command as never]));
    },
    show(members: string[]) { history.step(h.view); h.view = { members }; },
    undo() { const v = history.undo(store, h.view); if (v) h.view = v; return v !== null; },
    redo() { const v = history.redo(store); if (v) h.view = v; return v !== null; },
  };
  return h;
}

const addAggregate = { kind: 'add-aggregate', id: 'ag', name: 'Order', boundedContextId: 'bc' };
const rename = (name: string, id = 'bc') => ({ kind: 'rename-element', type: 'boundedContext', id, name });

describe('EditHistory', () => {
  it('takes back a change of the view only', async () => {
    const h = host();
    h.show([]);
    await h.tick();
    expect(h.undo()).toBe(true);
    expect(h.view.members).toEqual(['bc']);
    h.redo();
    expect(h.view.members).toEqual([]);
  });

  it('takes back a gesture that changes the model and the view in one step', async () => {
    const h = host();
    const before = structuredClone(h.store.toData());
    h.command(addAggregate);
    h.show(['bc', 'ag']);
    await h.tick();

    h.undo();
    expect(h.store.has('aggregates', 'ag')).toBe(false);
    expect(h.store.get('boundedContexts', 'bc')).toEqual(before.boundedContexts[0]);
    expect(h.view.members).toEqual(['bc']);
    expect(h.undo()).toBe(false);

    h.redo();
    expect(h.store.get('aggregates', 'ag')?.name).toBe('Order');
    expect(h.view.members).toEqual(['bc', 'ag']);
  });

  it('reports the files an undo has to write and delete', async () => {
    const h = host();
    h.command(addAggregate);
    await h.tick();
    h.store.clearChanges();
    h.undo();
    // the aggregate and the state model that was born with it
    expect(h.store.changes().deleted.map((d) => `${d.type}/${d.id}`).sort()).toEqual(['aggregates/ag', 'models/model-ag']);
  });

  it('undoes separate gestures one by one, newest first', async () => {
    const h = host();
    h.command(rename('A'));
    await h.tick();
    h.show([]);
    await h.tick();
    h.undo();
    expect(h.view.members).toEqual(['bc']);
    expect(h.store.get('boundedContexts', 'bc')?.name).toBe('A');
    h.undo();
    expect(h.store.get('boundedContexts', 'bc')?.name).toBe('Sales');
  });

  it('joins the keystrokes of a name, but not another element or a later edit', async () => {
    const h = host();
    for (const name of ['S', 'Sh', 'Shop']) { h.command(rename(name), 'rename:bc'); await h.tick(100); }
    h.command(rename('X', 'other'), 'rename:other');
    await h.tick();
    h.command(rename('Y', 'other'), 'rename:other');
    await h.tick();
    h.undo();
    expect(h.store.get('boundedContexts', 'other')?.name).toBe('X');
    h.undo();
    expect(h.store.get('boundedContexts', 'other')?.name).toBe('Other');
    h.undo();
    expect(h.store.get('boundedContexts', 'bc')?.name).toBe('Sales');
    expect(h.undo()).toBe(false);
  });

  it('skips a gesture that changed nothing', async () => {
    const h = host();
    h.command(rename('A'));
    await h.tick();
    expect(() => h.command({ kind: 'no-such-command' })).toThrow();
    await h.tick();
    h.undo();
    expect(h.store.get('boundedContexts', 'bc')?.name).toBe('Sales');
  });

  it('forgets what was undone once something else is done', async () => {
    const h = host();
    h.command(rename('A'));
    await h.tick();
    h.undo();
    h.command(rename('B'));
    await h.tick();
    expect(h.redo()).toBe(false);
    expect(h.store.get('boundedContexts', 'bc')?.name).toBe('B');
  });

  it('keeps what another view changed in other elements', async () => {
    const h = host();
    h.command(rename('A'));
    await h.tick();
    h.store.patch('boundedContexts', 'other', { name: 'Theirs' });
    h.undo();
    expect(h.store.get('boundedContexts', 'other')?.name).toBe('Theirs');
    expect(h.store.get('boundedContexts', 'bc')?.name).toBe('Sales');
  });

  it('refuses, touching nothing, when another view changed the same element', async () => {
    const h = host();
    h.command(rename('A'));
    await h.tick();
    h.store.patch('boundedContexts', 'bc', { name: 'Theirs' });
    expect(() => h.undo()).toThrow(UndoConflict);
    expect(h.store.get('boundedContexts', 'bc')?.name).toBe('Theirs');
  });
});
