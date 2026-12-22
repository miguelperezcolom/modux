/**
 * What is around the pages and the models: the shell that federates the UIs, the addresses the
 * system answers at, the domains those addresses hang from, and the tables of codes.
 */

import { nested, type Element } from '../store.js';
import { add, CommandError, type Handler, remove } from '../spec.js';
import { mustGet } from './models.js';
import { t } from '../../i18n/index.js';

const blank = (value: unknown) => value === undefined || value === null || String(value).trim() === '';
const text = (value: unknown) => (blank(value) ? null : String(value).trim());
type Row = Record<string, unknown>;
const rows = (value: unknown): Row[] => (Array.isArray(value) ? (value as Row[]) : []);

export const SURFACE_COMMANDS: Record<string, Handler> = {
  // ---- shells --------------------------------------------------------------

  'add-ui-shell': add({ type: 'uiShells', init: (c) => ({ title: c.name, serviceIds: [] }) }),
  'remove-ui-shell': remove({ type: 'uiShells' }),

  'set-ui-shell': (store, command) => {
    const shell = mustGet(store, 'uiShells', command.id, 'store.kind.uiShell');
    const patch: Row = {};
    for (const key of ['title', 'url', 'designSystem']) if (key in command) patch[key] = text((command as Row)[key]);
    store.patch('uiShells', shell.id, patch);
  },

  'add-ui-shell-service': (store, command) => {
    const shell = mustGet(store, 'uiShells', command.id, 'store.kind.uiShell');
    if (!store.has('services', String(command.targetId))) throw new CommandError(t('store.unknown.service', { id: command.targetId }));
    store.addToList('uiShells', shell.id, 'serviceIds', String(command.targetId));
  },

  'remove-ui-shell-service': (store, command) => {
    store.removeFromList('uiShells', String(command.id), 'serviceIds', String(command.targetId));
  },

  // ---- where an interface and a url answer ---------------------------------

  /** The root is a real path, so an empty one is kept as such. */
  'set-ui-path': (store, command) => {
    const ui = mustGet(store, 'uis', command.id, 'store.kind.ui');
    store.patch('uis', ui.id, { path: String(command.path ?? '').trim() });
  },

  'set-url': (store, command) => {
    const url = store.get('urls', String(command.id));
    if (!url) throw new CommandError(t('store.unknown.url', { id: command.id }));
    store.patch('urls', url.id, { url: text(command.uri) });
  },

  // ---- domains -------------------------------------------------------------

  'add-domain': add({ type: 'domains', init: () => ({ records: [] }) }),
  'remove-domain': remove({ type: 'domains' }),

  'set-domain-provider': (store, command) => {
    const domain = mustGet(store, 'domains', command.id, 'store.kind.domain');
    store.patch('domains', domain.id, { provider: text(command.provider) });
  },

  'add-domain-record': (store, command) => {
    const domain = mustGet(store, 'domains', command.id, 'store.kind.domain');
    store.patch('domains', domain.id, {
      records: [...rows(domain.records), { name: text(command.name) ?? '@', type: command.type ?? 'TXT', value: String(command.value ?? '') }],
    });
  },

  /** A record has no id: it is told by its place in the list. */
  'set-domain-record': (store, command) => {
    const domain = mustGet(store, 'domains', command.id, 'store.kind.domain');
    store.patch('domains', domain.id, {
      records: rows(domain.records).map((r, i) => {
        if (i !== command.index) return r;
        const next = { ...r };
        for (const key of ['name', 'type', 'value', 'purpose']) if (key in command) next[key] = text((command as Row)[key]);
        return next;
      }),
    });
  },

  'remove-domain-record': (store, command) => {
    const domain = mustGet(store, 'domains', command.id, 'store.kind.domain');
    store.patch('domains', domain.id, { records: rows(domain.records).filter((_, i) => i !== command.index) });
  },

  // ---- data somebody maintains, and closed lists ---------------------------

  'add-code-table': add({ type: 'codeTables', init: (c) => ({ boundedContextId: c.boundedContextId ?? null, fields: [] }) }),
  'remove-code-table': remove({ type: 'codeTables' }),

  'add-feature-switch': add({ type: 'featureSwitches', init: (c) => ({ boundedContextId: c.boundedContextId ?? null, type: 'bool' }) }),
  'remove-feature-switch': remove({ type: 'featureSwitches' }),

  'add-enum-value': (store, command) => {
    const list = mustGet(store, 'enums', command.id, 'store.kind.enum');
    const value = text(command.name);
    const values = nested(list.values);
    if (!value || values.some((v) => (v.name ?? v.id) === value)) return;
    store.patch('enums', list.id, { values: [...values, { id: value, name: value }] });
  },

  'remove-enum-value': (store, command) => {
    const list = mustGet(store, 'enums', command.id, 'store.kind.enum');
    store.patch('enums', list.id, { values: nested(list.values).filter((v) => (v.id ?? v.name) !== command.valueId) });
  },

  'set-content-type-store': (store, command) => {
    const type = mustGet(store, 'contentTypes', command.id, 'store.kind.contentType');
    const kept = text(command.contentStoreId);
    if (kept) mustGet(store, 'contentStores', kept, 'store.kind.contentStore');
    store.patch('contentTypes', type.id, { contentStoreId: kept });
  },

  /** What a `file` field holds. */
  'set-model-field-content-type': (store, command) => {
    const model = mustGet(store, 'models', command.modelId, 'store.kind.model');
    const type = text(command.contentTypeId);
    if (type) mustGet(store, 'contentTypes', type, 'store.kind.contentType');
    store.patch('models', model.id, {
      fields: (nested(model.fields) as Element[]).map((f) => (f.id === command.fieldId ? { ...f, contentTypeId: type } : f)),
    });
  },
};
