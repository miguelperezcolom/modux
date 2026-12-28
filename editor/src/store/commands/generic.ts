/**
 * The commands that work on any element, driven by the schema of the model. They write exactly the
 * field they are told, checked against what the model accepts, and wire nothing else.
 */
import { t } from '../../i18n/index.js';
import { fieldAt, fieldsOf, fits, indexOf, referencesTo, rootDef, valueAt, type Path } from '../schema.js';
import { CommandError, type Handler } from '../spec.js';
import type { Element } from '../store.js';

/** A copy of `value` with what is at `path` replaced; the pieces on the way are created. */
function withValue(value: unknown, [step, ...rest]: Path, to: unknown): unknown {
  const next = (inner: unknown) => (rest.length ? withValue(inner, rest, to) : to);
  if (typeof step === 'number' || Array.isArray(value)) {
    const list = Array.isArray(value) ? [...value] : [];
    const i = indexOf(list, step);
    list[i] = next(list[i]);
    return list;
  }
  const object = (value ?? {}) as Record<string, unknown>;
  return { ...object, [step]: next(object[step]) };
}

/** Every item a path goes through is there: a position may be the next free one, an id may not. */
function reachable(element: Element, type: string, path: Path): boolean {
  return path.every((step, i) => {
    if (!i || fieldAt(type, path.slice(0, i))?.kind !== 'list') return true;
    const list = (valueAt(element, path.slice(0, i)) ?? []) as unknown[];
    const at = indexOf(list, step);
    return at >= 0 && at <= list.length;
  });
}

export const GENERIC_COMMANDS: Record<string, Handler> = {
  'set-element-field': (store, { type, id, path, value }) => {
    const element = store.get(type, id);
    if (!element) throw new CommandError(t('store.error.unknownKind', { kind: type, id }));
    const where = `${type}/${id}: ${(path as Path).join('.')}`;
    const field = fieldAt(type, path);
    if (!field || !reachable(element, type, path)) throw new CommandError(t('store.error.fieldNotFound', { field: where }));
    // everything else refers to an element by its id
    if (field.name === 'id') throw new CommandError(t('store.error.idIsFixed'));
    if (!fits(field, value)) throw new CommandError(t('store.error.valueNotValid', { field: where }));
    store.put(type, withValue(element, path, value) as Element);
  },

  /** A piece at the end of a list inside an element: an operation of a gateway, a value… */
  'add-piece': (store, { type, id, list, piece }) => {
    const element = store.get(type, id);
    if (!element) throw new CommandError(t('store.error.unknownKind', { kind: type, id }));
    if (fieldAt(type, [list])?.kind !== 'list') throw new CommandError(t('store.error.fieldNotFound', { field: `${type}/${id}: ${list}` }));
    const pieces = (element[list] ?? []) as Element[];
    if (!pieces.some((p) => p.id === (piece as Element).id)) store.patch(type, id, { [list]: [...pieces, piece] });
  },

  'remove-piece': (store, { type, id, list, pieceId }) => {
    const pieces = store.get(type, id)?.[list] as Element[] | undefined;
    if (pieces?.some((p) => p.id === pieceId)) store.patch(type, id, { [list]: pieces.filter((p) => p.id !== pieceId) });
  },

  /** One more in a list of references. */
  'add-reference': (store, { type, id, field, value }) => {
    const element = store.get(type, id);
    if (!element) throw new CommandError(t('store.error.unknownKind', { kind: type, id }));
    if (fieldAt(type, [field])?.kind !== 'refs') throw new CommandError(t('store.error.fieldNotFound', { field: `${type}/${id}: ${field}` }));
    const refs = (element[field] ?? []) as string[];
    if (!refs.includes(value)) store.patch(type, id, { [field]: [...refs, value] });
  },

  'remove-reference': (store, { type, id, field, value }) => {
    const refs = store.get(type, id)?.[field] as string[] | undefined;
    if (refs?.includes(value)) store.patch(type, id, { [field]: refs.filter((r) => r !== value) });
  },

  'add-element': (store, { type, id, name }) => {
    const def = rootDef(type);
    if (!def) throw new CommandError(t('store.error.unknownKind', { kind: type, id }));
    if (store.has(type, id)) return;
    const has = (field: string) => fieldsOf(def).some((f) => f.name === field);
    const projects = store.all('projects');
    store.put(type, {
      id,
      ...(name && has('name') ? { name } : {}),
      ...(has('projectId') && projects.length === 1 ? { projectId: projects[0].id } : {}),
    });
  },

  'remove-element': (store, { type, id }) => {
    if (!store.has(type, id)) return;
    // a note of a workshop or a story holds nothing back: it goes on as a sketch
    const users = referencesTo(store, id).filter((u) => u.type !== 'workshops' && u.type !== 'stories');
    if (users.length)
      throw new CommandError(t('store.error.elementInUse', { users: users.slice(0, 5).map((u) => u.name).join(', ') + (users.length > 5 ? '…' : '') }));
    store.remove(type, id);
  },
};
