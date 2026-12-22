/**
 * The properties of the elements that are more than a name: the menu of an app, what a page shows
 * and fires, the fields of a model, where a url answers, the records of a domain. Each edit is one
 * command, as everywhere else in the panel.
 */
import { html, nothing, type TemplateResult } from 'lit';
import type { ModuxCommand } from '../commands.js';
import type { ModuxModel, UiMenuEntryRef } from '../model.js';
import { t } from '../i18n/index.js';
import { domainOf, flatMenu } from './view-lines.js';

export interface PropsHost {
  model: ModuxModel;
  run(command: ModuxCommand): void;
  /** Show another element's properties. */
  select(id: string): void;
}

const value = (e: Event) => (e.target as HTMLInputElement | HTMLSelectElement).value;
const named = <T extends { id: string; name: string }>(list?: T[]) => [...(list ?? [])].sort((a, b) => a.name.localeCompare(b.name));
const options = (list: { id: string; name: string }[], current?: string | null, prefix = '') =>
  list.map((x) => html`<option value=${prefix + x.id} ?selected=${prefix + x.id === current}>${x.name}</option>`);
const group = (label: string, list: { id: string; name: string }[], current: string | undefined, prefix: string) =>
  (list.length ? html`<optgroup label=${label}>${options(list, current, prefix)}</optgroup>` : nothing);

/** Enter saves a text field, and never reaches the canvas shortcuts. */
const keys = (e: KeyboardEvent) => { e.stopPropagation(); if (e.key === 'Enter') (e.target as HTMLElement).blur(); };
const field = (label: string, current: string | undefined, set: (v: string) => void, placeholder = '') => html`
  <label>${label}</label><input .value=${current ?? ''} placeholder=${placeholder} @keydown=${keys} @change=${(e: Event) => set(value(e))} />`;
const pick = (label: string, list: { id: string; name: string }[], current: string | undefined, set: (v: string | null) => void, none = t('archi.props.none')) => html`
  <label>${label}</label><select @change=${(e: Event) => set(value(e) || null)}>
    <option value="" ?selected=${!current}>${none}</option>${options(list, current)}</select>`;
const useCases = (m: ModuxModel) => named([...m.boundedContexts.flatMap((c) => c.useCases ?? []), ...(m.looseUseCases ?? [])]);

/** The basic types a field can take. A `file` holds contents, of a declared type or of any. */
export const FIELD_TYPES = ['string', 'integer', 'number', 'money', 'bool', 'date', 'time', 'dateTime', 'file'];

/** The fields of a model: what an aggregate's state, a command, a result or a page is made of. */
export function fieldsPanel({ model: m, run, select }: PropsHost, modelId: string): TemplateResult | typeof nothing {
  const model = (m.models ?? []).find((x) => x.id === modelId);
  if (!model) return nothing;
  const others = { model: named((m.models ?? []).filter((x) => x.id !== modelId)), enum: named(m.enums), 'value-object': named(m.valueObjects), entity: named(m.entities) };
  // the default field name is model content: it is persisted, so it is not translated
  const add = () => run({ kind: 'add-model-field', modelId, fieldId: `f-${Date.now()}`, name: t('archi.default.fieldN', { n: (model.fields?.length ?? 0) + 1 }), type: 'string' });
  return html`<div class="sec"><span>${t('archi.props.fields')}</span><button @click=${add}>${t('archi.props.addField')}</button></div>
    ${(model.fields ?? []).map((f) => {
      const current = f.ref ? `${f.ref.kind}:${f.ref.id}` : f.type ?? 'string';
      const retype = (e: Event) => {
        const v = value(e), cut = v.indexOf(':');
        if (cut > 0) run({ kind: 'set-model-field-type', modelId, fieldId: f.id, type: v.slice(0, cut), targetId: v.slice(cut + 1) });
        else run({ kind: 'set-model-field-type', modelId, fieldId: f.id, type: 'primitive', targetId: v });
      };
      return html`<div class="rowx fieldrow">
        <input .value=${f.name} @keydown=${keys} @change=${(e: Event) => run({ kind: 'set-model-field', modelId, fieldId: f.id, name: value(e), type: f.type ?? 'string' })} />
        <select @change=${retype}>
          <optgroup label=${t('archi.props.basicTypes')}>${FIELD_TYPES.map((ft) => html`<option value=${ft} ?selected=${ft === current}>${ft}</option>`)}</optgroup>
          ${group(t('archi.kind.model'), others.model, current, 'model:')}
          ${group(t('archi.element.valueObject'), others['value-object'], current, 'value-object:')}
          ${group(t('archi.element.entity'), others.entity, current, 'entity:')}
          ${group(t('archi.kind.enum'), others.enum, current, 'enum:')}
        </select>
        <button title=${t('archi.props.removeField')} @click=${() => run({ kind: 'remove-model-field', modelId, fieldId: f.id })}>✕</button>
        <div class="flags">
          <label><input type="checkbox" .checked=${f.required === true} @change=${(e: Event) => run({ kind: 'set-model-field-required', modelId, fieldId: f.id, required: (e.target as HTMLInputElement).checked })} /> ${t('archi.props.required')}</label>
          <label><input type="checkbox" .checked=${f.collection === true} @change=${(e: Event) => run({ kind: 'set-model-field-collection', modelId, fieldId: f.id, collection: (e.target as HTMLInputElement).checked })} /> ${t('archi.props.collection')}</label>
          ${f.ref ? html`<button @click=${() => select(f.ref!.id)}>→</button>` : nothing}
          ${!f.ref && f.type === 'file' ? html`<select @change=${(e: Event) => run({ kind: 'set-model-field-content-type', modelId, fieldId: f.id, contentTypeId: value(e) || null })}>
            <option value="" ?selected=${!f.contentTypeId}>${t('archi.props.anyContent')}</option>${options(named(m.contentTypes), f.contentTypeId)}</select>` : nothing}
        </div></div>`;
    })}
    ${model.fields?.length ? nothing : html`<div class="hintx">${t('archi.props.noFields')}</div>`}`;
}

/** One entry of a menu opens or fires exactly one thing; the ones with a submenu only group. */
function menuPanel({ model: m, run }: PropsHost, appId: string): TemplateResult {
  const app = m.uiApps!.find((a) => a.id === appId)!;
  const rows = flatMenu(app.menuItems);
  const aim = (item: UiMenuEntryRef, v: string) => {
    const cut = v.indexOf(':'), kind = v.slice(0, cut), id = cut < 0 ? null : v.slice(cut + 1);
    const at = { appId, itemId: item.id, label: item.label };
    if (kind === 'app') run({ kind: 'set-menu-app', ...at, toAppId: id });
    else if (kind === 'uc') run({ kind: 'set-menu-use-case', ...at, useCaseId: id } as ModuxCommand);
    else if (kind === 'agg') run({ kind: 'set-menu-aggregate', ...at, aggregateId: id } as ModuxCommand);
    else run({ kind: 'set-menu-page', ...at, pageId: id } as ModuxCommand);
  };
  const add = () => run({ kind: 'add-menu-item', appId, itemId: `mi-${Date.now()}`, label: t('archi.props.newEntry') });
  return html`<div class="sec"><span>${t('archi.props.menu')}</span><button @click=${add}>${t('archi.props.addEntry')}</button></div>
    ${rows.map(({ item, depth }) => {
      const now = item.pageId ? `page:${item.pageId}` : item.uiAdapterId ? `app:${item.uiAdapterId}` : item.useCaseId ? `uc:${item.useCaseId}` : item.aggregateId ? `agg:${item.aggregateId}` : undefined;
      return html`<div class="rowx" style="padding-left:${depth * 14}px">
        <input .value=${item.label} ?disabled=${!item.id} @keydown=${keys} @change=${(e: Event) => run({ kind: 'rename-menu-item', appId, itemId: item.id!, name: value(e) })} />
        ${item.children?.length ? html`<span></span>` : html`<select @change=${(e: Event) => aim(item, value(e))}>
          <option value="" ?selected=${!now}>${t('archi.props.opensNothing')}</option>
          ${group(t('archi.element.page'), named(m.pages), now, 'page:')}
          ${group(t('archi.element.useCase'), useCases(m), now, 'uc:')}
          ${group(t('archi.element.aggregate'), named(m.aggregates), now, 'agg:')}
          ${group(t('archi.element.uiApp'), named((m.uiApps ?? []).filter((a) => a.id !== appId)), now, 'app:')}
        </select>`}
        <button title=${t('archi.props.removeEntry')} @click=${() => run({ kind: 'remove-menu-item', appId, itemId: item.id, label: item.label })}>✕</button></div>`;
    })}
    ${rows.length ? nothing : html`<div class="hintx">${t('archi.props.noMenu')}</div>`}`;
}

const PAGE_TYPES = ['PAGE', 'CRUD', 'FORM', 'DASHBOARD', 'WIZARD'];
function pagePanel(host: PropsHost, id: string): TemplateResult {
  const { model: m, run } = host;
  const page = m.pages!.find((p) => p.id === id)!;
  const free = useCases(m).filter((u) => !(page.buttons ?? []).some((b) => b.useCaseId === u.id));
  return html`
    <label>${t('archi.props.pageType')}</label><select @change=${(e: Event) => run({ kind: 'set-page-type', pageId: id, pageType: value(e) })}>
      ${PAGE_TYPES.map((x) => html`<option value=${x} ?selected=${x === (page.type ?? 'PAGE')}>${x}</option>`)}</select>
    ${field(t('archi.props.path'), page.route, (path) => run({ kind: 'set-page-route', pageId: id, path }))}
    ${pick(t('archi.props.viewModel'), named(m.models), page.modelId, (modelId) => run({ kind: 'set-page-model', pageId: id, modelId }))}
    <div class="sec"><span>${t('archi.props.buttons')}</span></div>
    ${(page.buttons ?? []).filter((b) => b.useCaseId).map((b) => html`<div class="rowx" style="grid-template-columns:1fr auto">
      <input .value=${b.label} @keydown=${keys} @change=${(e: Event) => run({ kind: 'set-page-button', pageId: id, useCaseId: b.useCaseId, label: value(e), mappingId: b.mappingId } as ModuxCommand)} />
      <button title=${t('archi.props.removeButton')} @click=${() => run({ kind: 'remove-page-button', pageId: id, useCaseId: b.useCaseId! })}>✕</button></div>`)}
    ${free.length ? html`<div class="rowx" style="grid-template-columns:1fr"><select @change=${(e: Event) => {
        const useCaseId = value(e); (e.target as HTMLSelectElement).value = '';
        if (useCaseId) run({ kind: 'add-page-button', pageId: id, useCaseId });
      }}><option value="">${t('archi.props.addButton')}</option>${options(free)}</select></div>` : nothing}
    ${page.modelId ? fieldsPanel(host, page.modelId) : nothing}`;
}

const DNS_PROVIDERS = [['NETLIFY', 'Netlify'], ['CLOUDFLARE', 'Cloudflare'], ['HETZNER', 'Hetzner'], ['GODADDY', 'GoDaddy']].map(([id, name]) => ({ id, name }));
const DNS_TYPES = ['A', 'AAAA', 'CNAME', 'MX', 'TXT'];
function domainPanel({ model: m, run }: PropsHost, id: string): TemplateResult {
  const domain = m.domains!.find((d) => d.id === id)!;
  return html`${pick(t('archi.props.dnsProvider'), DNS_PROVIDERS, domain.provider, (provider) => run({ kind: 'set-domain-provider', id, provider }), t('archi.props.dnsByHand'))}
    <div class="sec"><span>${t('archi.props.dnsRecords')}</span><button @click=${() => run({ kind: 'add-domain-record', id })}>${t('archi.props.addRecord')}</button></div>
    ${(domain.records ?? []).map((r, index) => {
      const set = (key: 'name' | 'type' | 'value') => (e: Event) => run({ kind: 'set-domain-record', id, index, [key]: value(e) } as ModuxCommand);
      return html`<div class="rowx" style="grid-template-columns:1fr 82px auto">
        <input .value=${r.name ?? '@'} @keydown=${keys} @change=${set('name')} />
        <select @change=${set('type')}>${DNS_TYPES.map((x) => html`<option value=${x} ?selected=${x === r.type}>${x}</option>`)}</select>
        <button title=${t('archi.props.removeRecord')} @click=${() => run({ kind: 'remove-domain-record', id, index })}>✕</button>
        <input style="grid-column:1/-1" .value=${r.value ?? ''} @keydown=${keys} @change=${set('value')} /></div>`;
    })}
    <div class="hintx">${t('archi.props.dnsNote')}</div>`;
}

const DESIGN_SYSTEMS = ['VAADIN', 'ORACLE_REDWOOD', 'SALESFORCE_SLDS', 'SAP_UI5', 'SAP_FIORI', 'GITHUB_PRIMER'].map((id) => ({ id, name: id }));
/** What is specific to this element, or nothing when a name and a description say it all. */
export function specificProps(host: PropsHost, kind: string, id: string): TemplateResult | typeof nothing {
  const { model: m, run } = host;
  if (kind === 'ui-app' && m.uiApps?.some((a) => a.id === id)) {
    const app = m.uiApps.find((a) => a.id === id)!;
    return html`${pick(t('archi.props.viewModel'), named(m.models), app.modelId, (modelId) => run({ kind: 'set-app-model', appId: id, modelId }))}${menuPanel(host, id)}`;
  }
  if (kind === 'page' && m.pages?.some((p) => p.id === id)) return pagePanel(host, id);
  if (kind === 'dns-domain' && m.domains?.some((d) => d.id === id)) return domainPanel(host, id);
  const ui = m.uis?.find((x) => x.id === id);
  if (ui) return field(t('archi.props.path'), ui.path, (path) => run({ kind: 'set-ui-path', id, path }), '/');
  const url = m.urls?.find((x) => x.id === id);
  if (url) return html`${field(t('archi.props.address'), url.url, (uri) => run({ kind: 'set-url', id, uri }), 'https://www.acme.com')}
    <label>${t('archi.props.inDomain')}</label><div class="ro">${m.domains?.find((d) => d.id === domainOf(m, url.url))?.name ?? '—'}</div>`;
  const shell = m.uiShells?.find((x) => x.id === id);
  if (shell) return html`${field(t('archi.props.title'), shell.title, (title) => run({ kind: 'set-ui-shell', id, title }))}
    ${field(t('archi.props.address'), shell.url, (v) => run({ kind: 'set-ui-shell', id, url: v }))}
    ${pick(t('archi.props.designSystem'), DESIGN_SYSTEMS, shell.designSystem, (designSystem) => run({ kind: 'set-ui-shell', id, designSystem }), t('archi.props.defaultValue'))}`;
  const type = m.contentTypes?.find((x) => x.id === id);
  if (type) return pick(t('archi.element.contentStore'), named(m.contentStores), type.contentStoreId, (contentStoreId) => run({ kind: 'set-content-type-store', id, contentStoreId }));
  const list = m.enums?.find((x) => x.id === id);
  if (list) {
    const add = (e: Event) => { const input = e.target as HTMLInputElement; if (input.value.trim()) run({ kind: 'add-enum-value', id, name: input.value.trim() }); input.value = ''; };
    return html`<div class="sec"><span>${t('archi.props.values')}</span></div>
      ${(list.values ?? []).map((v) => html`<div class="rowx" style="grid-template-columns:1fr auto"><div class="ro">${v.name}</div>
        <button title=${t('archi.props.removeValue')} @click=${() => run({ kind: 'remove-enum-value', id, valueId: v.id })}>✕</button></div>`)}
      <div class="rowx" style="grid-template-columns:1fr"><input placeholder=${t('archi.props.newValue')} @keydown=${keys} @change=${add} /></div>`;
  }
  if (m.models?.some((x) => x.id === id)) return fieldsPanel(host, id);
  return nothing;
}
