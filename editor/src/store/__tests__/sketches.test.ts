import { describe, expect, it } from 'vitest';
import { apply, applyAll } from '../apply.js';
import { conversions, momentsOf, notesIn, notesOf, placed, without, type SketchNote } from '../sketches.js';
import { ModelStore } from '../store.js';

const store = (notes: unknown[], more: Record<string, unknown[]> = {}, w: object = {}) => {
  const s = new ModelStore();
  s.put('workshops', { id: 'ws', name: 'Loans', notes, ...w } as never);
  for (const [type, list] of Object.entries(more)) for (const e of list) s.put(type, e as never);
  return s;
};
const notes = (s: ModelStore) => notesOf(s.get('workshops', 'ws'));
const convert = (s: ModelStore, ...noteIds: string[]) => apply(s, { kind: 'convert-sketches', id: 'ws', noteIds });

describe('sketches', () => {
  it('each note becomes what it is, in the context of the workshop, and points at it', () => {
    const s = store([
      { id: 'a', kind: 'COMMAND', text: 'Prestar libro' }, { id: 'b', kind: 'EVENT', text: 'Libro prestado' }, { id: 'c', kind: 'POLICY', text: 'Avisar al socio' },
      { id: 'd', kind: 'ACTOR', text: 'Bibliotecario/a' }, { id: 'e', kind: 'AGGREGATE', text: 'Préstamo' }, { id: 'f', kind: 'READ_MODEL', text: 'Mis préstamos' },
      { id: 'g', kind: 'EXTERNAL_SYSTEM', text: 'Correo' }, { id: 'h', kind: 'HOTSPOT', text: '¿Y si ya tiene tres?' },
    ], { boundedContexts: [{ id: 'bc', name: 'Loans' }] }, { boundedContextId: 'bc' });
    convert(s, 'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h');
    expect(notes(s).map((n) => n.elementId)).toEqual(['uc-prestar-libro', 'event-libro-prestado', 'policy-avisar-al-socio', 'role-bibliotecario-a', 'agg-prestamo', 'rm-mis-prestamos', 'ext-correo', undefined]);
    expect(s.get('useCases', 'uc-prestar-libro')).toMatchObject({ name: 'PrestarLibro', title: 'Prestar libro' });
    expect(s.get('useCases', 'policy-avisar-al-socio')).toMatchObject({ policy: true });
    expect(s.get('domainEvents', 'event-libro-prestado')).toMatchObject({ name: 'LibroPrestado', description: 'Libro prestado' });
    expect(s.get('roles', 'role-bibliotecario-a')).toMatchObject({ name: 'Bibliotecario a' });
    expect(s.get('models', 'model-prestamo')).toBeTruthy();
    expect(s.get('boundedContexts', 'bc')).toMatchObject({
      useCaseIds: ['uc-prestar-libro', 'policy-avisar-al-socio'], domainEventIds: ['event-libro-prestado'], aggregateIds: ['agg-prestamo'], readModelIds: ['rm-mis-prestamos'],
    });
  });

  it('what is already in the model is linked, not made again, and stays where it is', () => {
    const s = store([{ id: 'a', kind: 'EVENT', text: 'book lent' }, { id: 'b', kind: 'COMMAND', text: 'Notify' }, { id: 'c', kind: 'EVENT', text: 'Lost' }, { id: 'd', kind: 'EVENT', text: 'lost' }],
      { integrationEvents: [{ id: 'ie', name: 'BookLent' }], useCases: [{ id: 'p', name: 'Notify', policy: true }], boundedContexts: [{ id: 'bc', name: 'X' }] }, { boundedContextId: 'bc' });
    convert(s, 'a', 'b', 'c', 'd');
    // a policy is not the command that has its name
    expect(notes(s).map((n) => n.elementId)).toEqual(['ie', 'uc-notify', 'event-lost', 'event-lost']);
    expect(s.all('domainEvents')).toHaveLength(1);
  });

  it('what has no usable name is left as it was', () => {
    const s = store([{ id: 'a', kind: 'EVENT', text: '3 days later' }, { id: 'b', kind: 'COMMAND', text: '???' }, { id: 'c', kind: 'EVENT', text: 'Paid' }]);
    expect(conversions(s, notes(s)).left.map((n) => n.id)).toEqual(['a', 'b']);
    convert(s, 'a', 'b', 'c');
    expect(notes(s).map((n) => n.elementId)).toEqual([undefined, undefined, 'event-paid']);
  });

  it('a question ends in a requirement or a decision, with its words', () => {
    const s = store([{ id: 'h', kind: 'HOTSPOT', text: 'How many at once?' }]);
    apply(s, { kind: 'convert-sketches', id: 'ws', noteIds: ['h'], settles: 'requirements' });
    expect(s.all('requirements')).toMatchObject([{ name: 'How many at once?' }]);
  });

  it('a context chosen later takes what was converted before, and not what is in another', () => {
    const s = store([{ id: 'a', kind: 'EVENT', text: 'Paid', elementId: 'paid' }, { id: 'b', kind: 'EVENT', text: 'Sent', elementId: 'sent' }],
      { domainEvents: [{ id: 'paid', name: 'Paid' }, { id: 'sent', name: 'Sent' }], boundedContexts: [{ id: 'one', name: 'One', domainEventIds: ['sent'] }, { id: 'two', name: 'Two' }] });
    apply(s, { kind: 'set-sketches-context', id: 'ws', boundedContextId: 'two' });
    expect(s.get('boundedContexts', 'two')!.domainEventIds).toEqual(['paid']);
    expect(s.get('boundedContexts', 'one')!.domainEventIds).toEqual(['sent']);
  });

  it('deleting the element, by any way, makes the note a sketch again; changing its type does not', () => {
    const s = store([{ id: 'a', kind: 'EVENT', text: 'Paid', elementId: 'paid' }, { id: 'b', kind: 'EVENT', text: 'Sent', elementId: 'sent' }],
      { domainEvents: [{ id: 'paid', name: 'Paid' }, { id: 'sent', name: 'Sent' }] });
    apply(s, { kind: 'remove-element', type: 'domainEvents', id: 'paid' });
    expect(notes(s)[0]).toEqual({ id: 'a', kind: 'EVENT', text: 'Paid' });
    applyAll(s, [{ kind: 'change-element-type', id: 'sent', from: 'domain-event', to: 'integration-event' } as never]);
    expect(notes(s)[1].elementId).toBe('sent');
    applyAll(s, [{ kind: 'remove-integration-event', id: 'sent' } as never]);
    expect(notes(s)[1].elementId).toBeUndefined();
  });

  it('a pasted list is a note per line, and a line can say its kind', () => {
    expect(notesIn('- Book lent\n\n2. command: Lend book\nsistema externo: Mail\nAt 10:30 it closes\nDuda: ¿y si tiene tres?\nPolítica: Avisar', 'EVENT')).toEqual([
      { kind: 'EVENT', text: 'Book lent' }, { kind: 'COMMAND', text: 'Lend book' }, { kind: 'EXTERNAL_SYSTEM', text: 'Mail' }, { kind: 'EVENT', text: 'At 10:30 it closes' },
      { kind: 'HOTSPOT', text: '¿y si tiene tres?' }, { kind: 'POLICY', text: 'Avisar' },
    ]);
  });

  it('a line with + goes with the one before', () => {
    expect(notesIn('Book lent\n+ Hotspot: And with three?\n+', 'EVENT')).toEqual([{ kind: 'EVENT', text: 'Book lent' }, { kind: 'HOTSPOT', text: 'And with three?', together: true }, { kind: 'EVENT', text: '+' }]);
  });

  it('a note goes to another moment, to one of its own, or away, and the others stay together', () => {
    const line = (text: string) => text.split(' ').flatMap((m) => [...m].map((id, i) => ({ id, kind: 'EVENT', text: id, ...(i ? { together: true } : {}) }))) as SketchNote[];
    const say = (list: SketchNote[]) => momentsOf(list).map((m) => m.map((n) => n.id).join('')).join(' ');
    const now = line('ab c d');
    expect(say(now)).toBe('ab c d');
    expect(say(placed(now, 'd', 0, true))).toBe('abd c');
    expect(say(placed(now, 'd', 0, false))).toBe('d ab c');
    expect(say(placed(now, 'a', 3, false))).toBe('b c d a');
    expect(say(placed(now, 'a', 1, true))).toBe('b ca d');
    expect(say(placed(now, 'b', 1, false))).toBe('a b c d');
    expect(say(placed(now, 'c', 1, true))).toBe('ab c d');
    expect(placed(now, 'c', 2, false)).toEqual(now);
    // the first of a moment goes: the next one does not fall into the moment before
    expect(say(without(line('c ab'), 'a'))).toBe('c b');
    expect(without(line('c ab'), 'a')[1]).not.toHaveProperty('together');
  });
});
