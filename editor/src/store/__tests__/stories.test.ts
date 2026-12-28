import { describe, expect, it } from 'vitest';
import { apply } from '../apply.js';
import { readEgon } from '../egon.js';
import { notesOf } from '../sketches.js';
import { sentenceFrom, sentencesOf, storyConversions } from '../stories.js';
import { ModelStore } from '../store.js';

const ids = () => { let n = 0; return () => `i${++n}`; };
const NOTES = [{ id: 'clerk', kind: 'ACTOR', text: 'Bibliotecario' }, { id: 'member', kind: 'ACTOR', text: 'Socio' }, { id: 'loan', kind: 'WORK_OBJECT', text: 'Préstamo' }, { id: 'mail', kind: 'EXTERNAL_SYSTEM', text: 'Correo' }];
const SENTENCES = [
  { id: 's1', actorNoteId: 'clerk', activity: 'apunta', objectNoteId: 'loan', then: [{ activity: 'al', noteId: 'member' }] },
  { id: 's2', actorNoteId: 'mail', activity: 'avisa de', objectNoteId: 'loan' },
];
const store = (more: Record<string, unknown[]> = {}, w: object = {}) => {
  const s = new ModelStore();
  s.put('stories', { id: 'st', name: 'X', notes: NOTES, sentences: SENTENCES, ...w } as never);
  for (const [type, list] of Object.entries(more)) for (const e of list) s.put(type, e as never);
  return s;
};
const story = (s: ModelStore) => s.get('stories', 'st')!;

describe('stories', () => {
  it('a sentence becomes a use case that its actor may use, and another system does nothing of ours', () => {
    const s = store({ boundedContexts: [{ id: 'bc', name: 'Loans' }] }, { boundedContextId: 'bc' });
    apply(s, { kind: 'convert-story', id: 'st' });
    expect(notesOf(story(s)).map((n) => n.elementId)).toEqual(['role-bibliotecario', 'role-socio', 'model-prestamo', 'ext-correo']);
    expect(sentencesOf(story(s)).map((x) => x.elementId)).toEqual(['uc-apunta-prestamo', undefined]);
    expect(s.get('useCases', 'uc-apunta-prestamo')).toMatchObject({ name: 'ApuntaPrestamo', title: 'apunta Préstamo' });
    expect(s.get('roles', 'role-bibliotecario')).toMatchObject({ allowedUseCaseIds: ['uc-apunta-prestamo'] });
    expect(s.get('roles', 'role-socio')!.allowedUseCaseIds ?? []).toEqual([]);
    expect(s.get('boundedContexts', 'bc')).toMatchObject({ useCaseIds: ['uc-apunta-prestamo'] });
    expect(s.all('models')).toEqual([expect.objectContaining({ id: 'model-prestamo', name: 'Prestamo' })]);
  });

  it('what was already in the model is linked, and who may use it is not changed', () => {
    const s = store({ useCases: [{ id: 'uc', name: 'ApuntaPrestamo' }], roles: [{ id: 'boss', name: 'Jefe', allowedUseCaseIds: ['uc'] }], aggregates: [{ id: 'agg', name: 'Prestamo' }], models: [{ id: 'm', name: 'Prestamo' }] });
    apply(s, { kind: 'convert-story', id: 'st' });
    expect(sentencesOf(story(s))[0].elementId).toBe('uc');
    expect(notesOf(story(s))[2].elementId).toBe('agg');
    expect(s.get('roles', 'role-bibliotecario')!.allowedUseCaseIds ?? []).toEqual([]);
  });

  it('a sentence said to be a use case that is already there makes no other', () => {
    const s = store({ useCases: [{ id: 'uc-lend', name: 'LendTool' }] }, { sentences: [{ ...SENTENCES[0], elementId: 'uc-lend' }] });
    apply(s, { kind: 'convert-story', id: 'st' });
    expect(s.all('useCases').map((u) => u.id)).toEqual(['uc-lend']);
    expect(sentencesOf(story(s))[0].elementId).toBe('uc-lend');
  });

  it('chosen sentences take with them only who and what they name', () => {
    const s = store();
    apply(s, { kind: 'convert-story', id: 'st', sentenceIds: ['s2'] });
    expect(notesOf(story(s)).map((n) => !!n.elementId)).toEqual([false, false, true, true]);
    expect(s.all('useCases')).toEqual([]);
  });

  it('two people who do the same share a use case, and both may use it', () => {
    const s = store({}, { sentences: [SENTENCES[0], { ...SENTENCES[0], id: 's3', actorNoteId: 'member' }] });
    apply(s, { kind: 'convert-story', id: 'st' });
    expect(s.all('useCases')).toHaveLength(1);
    expect(s.all('roles').map((r) => r.allowedUseCaseIds)).toEqual([['uc-apunta-prestamo'], ['uc-apunta-prestamo']]);
  });

  it('what is deleted lets its sentence and its note go, and a story holds nothing back', () => {
    const s = store();
    apply(s, { kind: 'convert-story', id: 'st' });
    apply(s, { kind: 'remove-element', type: 'models', id: 'model-prestamo' });
    apply(s, { kind: 'remove-use-case', id: 'uc-apunta-prestamo' } as never);
    expect(sentencesOf(story(s))).toEqual(SENTENCES);
    expect(notesOf(story(s))[2]).toEqual(NOTES[2]);
  });

  it('a sentence that names nobody of the story is refused', () => {
    expect(() => apply(store(), { kind: 'add-to-story', id: 'st', notes: [], sentences: [{ id: 'x', actorNoteId: 'nobody' }] })).toThrow();
  });

  it('a typed sentence uses who is already in the story, however it is written', () => {
    const made = sentenceFrom({ who: 'socio', activity: 'pide', what: 'Libro', andThen: 'al', whom: 'bibliotecario' }, NOTES as never, ids())!;
    expect(made.notes).toEqual([{ id: 'i1', kind: 'WORK_OBJECT', text: 'Libro' }]);
    expect(made.sentence).toEqual({ id: 'i2', actorNoteId: 'member', activity: 'pide', objectNoteId: 'i1', then: [{ activity: 'al', noteId: 'clerk' }] });
    expect(sentenceFrom({ who: 'socio', activity: ' ', what: '' }, [], ids())).toBeNull();
  });
});

/** Written by hand after the format: numbered arrows leave the actors, the others go on from a thing. */
const DRAWN = [
  { type: 'domainStory:activity', id: 'c3', name: 'signs', number: 2, source: 'a2', target: 'w2' },
  { type: 'domainStory:activity', id: 'c1', name: 'asks for', number: 1, source: 'a1', target: 'w1' },
  { type: 'domainStory:activity', id: 'c2', name: 'to the', number: null, source: 'w1', target: 'a2' },
  { type: 'domainStory:activity', id: 'c4', name: 'about', number: null, source: 'w2', target: 'w3' },
  { type: 'domainStory:activity', id: 'c5', name: 'lost', number: null, source: 'w4', target: 'w3' },
  { type: 'domainStory:actorPerson', id: 'a1', name: 'Member' }, { type: 'domainStory:actorSystem', id: 'a2', name: 'Desk' },
  { type: 'domainStory:workObjectDocument', id: 'w1', name: 'Book' }, { type: 'domainStory:workObjectFolder', id: 'w2', name: '' },
  { type: 'domainStory:workObjectDocument', id: 'w3', name: 'book' }, { type: 'domainStory:workObjectDocument', id: 'w4', name: 'Card' },
  { type: 'domainStory:group', id: 'g1', name: 'Desk hours' }, { type: 'domainStory:textAnnotation', id: 't1', text: 'Only on Mondays' },
  { info: 'How a book is lent' }, { version: '2.0.0' },
];

describe('Egon', () => {
  it('its arrows are read as sentences, in their order, and what has no place is counted', () => {
    const read = readEgon(JSON.stringify({ domain: {}, dst: DRAWN }), ids())!;
    const name = (id?: string) => read.notes.find((n) => n.id === id)?.text;
    expect(read.sentences.map((s) => [name(s.actorNoteId), s.activity, name(s.objectNoteId), ...(s.then ?? []).flatMap((x) => [x.activity, name(x.noteId)])])).toEqual([
      ['Member', 'asks for', 'Book', 'to the', 'Desk'], ['Desk', 'signs', 'Folder', 'about', 'Book'],
    ]);
    expect(read.notes.map((n) => n.kind)).toEqual(['ACTOR', 'EXTERNAL_SYSTEM', 'WORK_OBJECT', 'WORK_OBJECT', 'WORK_OBJECT']);
    expect(read).toMatchObject({ description: 'How a book is lent\nOnly on Mondays', left: 2 });
  });

  it('older and newer files say the same', () => {
    const want = readEgon(JSON.stringify(DRAWN), ids());
    expect(readEgon(JSON.stringify({ config: '{}', dst: JSON.stringify(DRAWN) }), ids())).toEqual(want);
    expect(readEgon(JSON.stringify({ iconSet: {}, domainStory: { businessObjects: DRAWN.filter((x) => 'type' in x), description: 'How a book is lent' } }), ids())).toEqual(want);
  });

  it('what is not a story is refused', () => {
    for (const text of ['', 'Member asks for a book', '{"a":1}', '[1,2]', '{"dst":"no"}']) expect(readEgon(text, ids())).toBeNull();
  });

  it('what it brings is a story that can be converted', () => {
    const s = new ModelStore(), read = readEgon(JSON.stringify(DRAWN), ids())!;
    s.put('stories', { id: 'st', name: 'X' } as never);
    apply(s, { kind: 'add-to-story', id: 'st', notes: read.notes, sentences: read.sentences });
    expect(storyConversions(s, story(s)).acts.map((a) => a.elementId)).toEqual(['uc-asks-for-book']);
  });
});
