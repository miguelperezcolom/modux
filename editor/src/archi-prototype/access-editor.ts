import { html, nothing } from 'lit';
import { keyed } from 'lit/directives/keyed.js';
import type { ModuxCommand } from '../commands.js';
import { t } from '../i18n/index.js';
import type { ModelStore } from '../store/store.js';
import { accessState, accessSuggestions, CONTEXT, PERMISSION } from '../store/use-case-access.js';

export function accessEditor(store: ModelStore, id: string, run: (command: ModuxCommand) => void) {
  const uc = store.get('useCases', id);
  if (!uc || uc.exposedAsRest !== true || uc.policy) return nothing;
  const { fields, rule, blocked, revision } = accessState(store, uc);
  const title = html`<div class="sec"><span>Modux Access</span></div>`;
  if (blocked) return html`${title}<div class="ro" style="grid-column:1/-1">${t('archi.access.conflict')}</div>`;
  const hints = accessSuggestions(store);
  const choices = (values: string[]) => [...new Set(values)].sort().map(v => html`<option value=${v}></option>`);
  const submit = (event: SubmitEvent) => {
    event.preventDefault();
    const data = new FormData(event.currentTarget as HTMLFormElement);
    run({ kind: 'set-use-case-access', id, revision, context: String(data.get('context')),
      permission: String(data.get('permission')), scopeField: String(data.get('scope')) });
  };
  const keys = (event: KeyboardEvent) => {
    event.stopPropagation();
    // Editing a name must never implicitly replace a policy on Enter.
    if (event.key === 'Enter' && event.target instanceof HTMLInputElement) event.preventDefault();
  };
  // Discard drafts when changing the selected operation, input model or saved policy.
  return keyed(JSON.stringify([id, revision]), html`${title}
    <form class="form" style="grid-column:1/-1;padding:0;grid-template-columns:96px minmax(0,1fr)" @submit=${submit} @keydown=${keys}>
      <div class="ro" style="grid-column:1/-1">${t('archi.access.hint')}</div>
      <label for="access-context">${t('archi.access.context')}</label>
      <input id="access-context" style="min-width:0" name="context" data-access="context" list="access-contexts"
        required pattern=${CONTEXT.source} title=${t('archi.access.contextHint')} placeholder="sales" .value=${rule?.context ?? ''}>
      <datalist id="access-contexts">${choices(hints.map(h => h.context))}</datalist>
      <label for="access-permission">${t('archi.access.permission')}</label>
      <input id="access-permission" style="min-width:0" name="permission" data-access="permission" list="access-permissions"
        required pattern=${PERMISSION.source} title=${t('archi.access.permissionHint')} placeholder="orders.create" .value=${rule?.permission ?? ''}>
      <datalist id="access-permissions">${choices(hints.map(h => h.permission))}</datalist>
      <label for="access-scope">${t('archi.access.scope')}</label>
      <select id="access-scope" name="scope" data-access="scope" required>
        <option value="">${t('archi.access.choose')}</option>
        <option value="*" ?selected=${rule?.scopeField === '*'}>${t('archi.access.global')}</option>
        ${fields.map(f => html`<option value=${f} ?selected=${f === rule?.scopeField}>${f}</option>`)}
      </select>
      ${fields.length ? nothing : html`<div class="hintx">${t('archi.access.fields')}</div>`}
      <div class="ro" style="grid-column:1/-1;overflow-wrap:anywhere" role="status">${rule
        ? t('archi.access.current', { context: rule.context, permission: rule.permission,
          scope: rule.scopeField === '*' ? t('archi.access.global') : rule.scopeField })
        : t(uc.publicAccess ? 'archi.access.public' : 'archi.access.empty')}</div>
      <button class="addprop" data-access="apply" style="grid-column:1/-1" type="submit">${t(rule ? 'archi.access.replace' : 'archi.access.apply')}</button>
    </form>`);
}
