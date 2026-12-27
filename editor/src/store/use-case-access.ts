import { nested, type Element, type ModelStore } from './store.js';
import { CommandError, type Handler } from './spec.js';
import { t } from '../i18n/index.js';

// Keep aligned with PortableService.access. A missing scope never means a global grant.
export const CONTEXT = /^[a-z][a-z0-9_\x2d]*$/;
export const PERMISSION = /^[a-z][a-zA-Z0-9_.\x2d]*$/;
function parse(value: unknown) {
  if (typeof value !== 'string') return;
  const [prefix, context, permission, scopeField, ...extra] = value.split(':');
  if (prefix !== 'modux-access' || !context || !permission || !scopeField || extra.length
    || !CONTEXT.test(context) || !PERMISSION.test(permission)
    || !(scopeField === '*' || /^[a-z][a-zA-Z0-9]*$/.test(scopeField))) return;
  return { context, permission, scopeField };
}

export function accessState(store: ModelStore, uc: Element) {
  const input = store.get('models', String(uc.inputModelId ?? ''));
  const fields = nested(input?.fields).filter(f => f.basicType === true && f.type === 'string'
    && !f.collection && !f.isEnum && typeof f.name === 'string' && /^[a-z][a-zA-Z0-9]*$/.test(f.name)
    && nested(f.validations).length && nested(f.validations).every(v => v.type === 'NotBlank'))
    .map(f => String(f.name));
  const scopes = uc.allowedScopes ?? [], roles = uc.allowedRoles ?? [];
  const rule = Array.isArray(scopes) && scopes.length === 1 ? parse(scopes[0]) : undefined;
  const blocked = !Array.isArray(roles) || roles.length !== 0 || !Array.isArray(scopes)
    || (scopes.length !== 0 && (!rule || uc.publicAccess === true))
    || (uc.publicAccess != null && typeof uc.publicAccess !== 'boolean');
  const revision = JSON.stringify([uc.publicAccess, scopes, roles, uc.inputModelId, fields]);
  return { fields, rule, blocked, revision };
}

export function accessSuggestions(store: ModelStore) {
  return store.all('useCases').flatMap(uc => Array.isArray(uc.allowedScopes)
    ? uc.allowedScopes.flatMap(s => { const rule = parse(s); return rule ? [rule] : []; }) : []);
}

/** One store patch, so observers never see a partially applied access rule. */
export const setUseCaseAccess: Handler = (store, { id, context, permission, scopeField, revision }) => {
  const uc = store.get('useCases', id);
  if (!uc || uc.exposedAsRest !== true || uc.policy) throw new CommandError(t('archi.access.unavailable'));
  const current = accessState(store, uc);
  if (current.blocked || current.revision !== revision) throw new CommandError(t('archi.access.conflict'));
  if (typeof context !== 'string' || !CONTEXT.test(context) || typeof permission !== 'string' || !PERMISSION.test(permission)
    || !(scopeField === '*' || current.fields.includes(scopeField))) throw new CommandError(t('archi.access.invalid'));
  store.patch('useCases', id, { publicAccess: false, allowedScopes: [`modux-access:${context}:${permission}:${scopeField}`] });
};
