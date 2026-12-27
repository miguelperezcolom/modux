/**
 * The properties of the elements that are more than a name: the menu of an app, what a page shows
 * and fires, the fields of a model, where a url answers, the records of a domain. Each edit is one
 * command, as everywhere else in the panel.
 */
import { html, nothing, type TemplateResult } from 'lit';
import type { ModuxCommand } from '../commands.js';
import type { AggregateRef, ModuxModel, ScenarioFactRef, ScenarioRef, UiMenuEntryRef, UseCaseRef } from '../model.js';
import { t } from '../i18n/index.js';
import { integrationPolicyPanel } from './integration-policy-panel.js';
import { workflowStepPanel } from './workflow-step-panel.js';
import { domainOf, flatMenu } from './view-lines.js';
import { catalogEntries, operationSteps } from './catalog.js';
import type { ViewDocument } from '../host/ide-fs.js';
import { requirementPanel, requirementTitle } from './requirements-panel.js';
import { FIRES, LISTS, allUseCases, fireFrom, flatContent, formModelOf, intoContent, screenFor, setNode, stopFiring } from './page-content.js';

export interface PropsHost {
  model: ModuxModel;
  run(command: ModuxCommand): void;
  /** Show another element's properties. */
  select(id: string): void;
  /** What a kind of element is called. */
  kindLabel?(kind: string): string;
  /** The views of the project; nothing when there is nobody to ask. */
  views?: ViewDocument[] | null;
  openView?(path: string): void;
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
const useCases = (m: ModuxModel) => named(allUseCases(m));

/** The basic types a field can take. A `file` holds contents, of a declared type or of any. */
export const FIELD_TYPES = ['string', 'integer', 'number', 'money', 'bool', 'date', 'time', 'dateTime', 'file'];

/** The rules a value can be asked to keep, and what the ones with a detail take. */
const RULES = ['NotEmpty', 'NotBlank', 'Size', 'Min', 'Max', 'DecimalMin', 'DecimalMax', 'Digits', 'Pattern', 'Email', 'Positive', 'PositiveOrZero', 'Negative', 'NegativeOrZero', 'Past', 'PastOrPresent', 'Future', 'FutureOrPresent'];
const RULE_DETAIL: Record<string, string> = { Size: '2..20', Min: '0', Max: '100', DecimalMin: '0.01', DecimalMax: '99.99', Digits: '5,2', Pattern: '[A-Z]{3}-\\d+' };
const ruleName = (type: string) => t(`archi.rule.${type}` as 'archi.rule.Size');

/** The fields of a model: what an aggregate's state, a command, a result or a page is made of. */
export function fieldsPanel({ model: m, run, select }: PropsHost, modelId: string, owner?: AggregateRef): TemplateResult | typeof nothing {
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
          ${owner && !f.ref && !f.collection && f.type !== 'file' ? html`<label title=${t('archi.props.uniqueHint')}><input type="checkbox" data-unique=${f.name} .checked=${owner.uniqueKeys?.some((k) => k.length === 1 && k[0] === f.name) === true}
            @change=${(e: Event) => run({ kind: 'set-aggregate-unique-field', id: owner.id, field: f.name, unique: (e.target as HTMLInputElement).checked })} /> ${t('archi.props.unique')}</label>` : nothing}
          ${f.ref ? html`<button @click=${() => select(f.ref!.id)}>→</button>` : nothing}
          ${!f.ref && f.type === 'file' ? html`<select @change=${(e: Event) => run({ kind: 'set-model-field-content-type', modelId, fieldId: f.id, contentTypeId: value(e) || null })}>
            <option value="" ?selected=${!f.contentTypeId}>${t('archi.props.anyContent')}</option>${options(named(m.contentTypes), f.contentTypeId)}</select>` : nothing}
          <select title=${t('archi.props.addRule')} @change=${(e: Event) => { const type = value(e); (e.target as HTMLSelectElement).value = ''; if (type) run({ kind: 'set-model-field-validation', modelId, fieldId: f.id, type }); }}>
            <option value="">${t('archi.props.addRule')}</option>${RULES.filter((r) => !f.validations?.some((v) => v.type === r)).map((r) => html`<option value=${r}>${ruleName(r)}</option>`)}</select>
        </div>
        <label style="grid-column:1/-1">${t('archi.props.classification')}
          <select data-classification=${f.name} @change=${(e: Event) => run({ kind: 'set-model-field-classification', modelId, fieldId: f.id, type: value(e) })}>
            ${['NONE', 'PII', 'SENSITIVE'].map((level) => html`<option value=${level} ?selected=${level === (f.piiClassification ?? 'NONE')}>${level}</option>`)}
          </select>
        </label>
        ${(f.validations ?? []).map((v) => html`<div class="rowx" style="grid-column:1/-1;grid-template-columns:1fr 1fr auto"><div class="ro">${ruleName(v.type)}</div>
          ${v.type in RULE_DETAIL ? html`<input data-rule=${v.type} placeholder=${RULE_DETAIL[v.type]} .value=${v.params ?? ''} @keydown=${keys} @change=${(e: Event) => run({ kind: 'set-model-field-validation', modelId, fieldId: f.id, type: v.type, params: value(e) })} />` : html`<span></span>`}
          <button title=${t('archi.props.removeRule')} @click=${() => run({ kind: 'remove-model-field-validation', modelId, fieldId: f.id, type: v.type })}>✕</button></div>`)}</div>`;
    })}
    ${model.fields?.length ? nothing : html`<div class="hintx">${t('archi.props.noFields')}</div>`}`;
}

/** One entry of a menu opens or fires exactly one thing; the ones with a submenu only group. */
function menuPanel({ model: m, run, select }: PropsHost, appId: string): TemplateResult {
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
        <button title=${t('archi.props.removeEntry')} @click=${() => run({ kind: 'remove-menu-item', appId, itemId: item.id, label: item.label })}>✕</button>
        ${item.pageId ? html`<button style="grid-column:1/-1;justify-self:start" @click=${() => select(item.pageId!)}>${t('archi.props.editPage')}</button>` : nothing}
        ${item.useCaseId && item.id ? html`<button style="grid-column:1/-1;justify-self:start" title=${t('archi.props.ownPageHint')} @click=${() => {
          const made = screenFor(m, item.useCaseId!, appId, item.id); made.commands.forEach(run); select(made.pageId);
        }}>${t('archi.props.ownPage')}</button>` : nothing}</div>`;
    })}
    ${rows.length ? nothing : html`<div class="hintx">${t('archi.props.noMenu')}</div>`}`;
}

/** The catalog of transformations of the generator (MappingTransform). */
const TRANSFORMS = ['TEMPLATE', 'CONSTANT', 'DEFAULT', 'LOOKUP', 'FORMAT_DATE', 'PARSE_DATE', 'SCALE', 'UPPER', 'LOWER', 'TRIM'];
const NO_ARGUMENT = ['UPPER', 'LOWER', 'TRIM'], NO_SOURCE = ['TEMPLATE', 'CONSTANT'];

/** A mapping, field by field of what it makes: where each one comes from and what is done to it. */
export function mappingPanel({ model: m, run }: PropsHost, id: string): TemplateResult | typeof nothing {
  const mapping = m.modelMappings?.find((x) => x.id === id);
  if (!mapping) return nothing;
  const source = m.models?.find((x) => x.id === mapping.sourceModelId), target = m.models?.find((x) => x.id === mapping.targetModelId);
  return html`<div class="sec"><span>${source?.name ?? '—'} → ${target?.name ?? '—'}</span></div>
    ${(target?.fields ?? []).map((f) => {
      const rule = mapping.rules?.find((r) => r.targetFieldId === f.id);
      if (rule?.complex) return html`<div class="rowx" style="grid-template-columns:1fr 2fr"><div class="ro">${f.name}</div><div class="ro">${t('archi.props.ruleInYaml')}</div></div>`;
      const set = (patch: { sourceId?: string | null; transform?: string | null; argument?: string | null }) =>
        run({ kind: 'set-mapping-field', id, targetId: f.id, sourceId: rule?.sourceFieldId ?? null, transform: rule?.transform ?? null, argument: rule?.argument ?? null, ...patch });
      const how = rule?.transform;
      return html`<div class="rowx" data-target=${f.id} style="grid-template-columns:1fr 1fr 1fr">
        <div class="ro">${f.name}</div>
        <select title=${t('archi.props.comesFrom')} @change=${(e: Event) => set({ sourceId: value(e) || null })}>
          <option value="" ?selected=${!rule?.sourceFieldId}>${how && NO_SOURCE.includes(how) ? '—' : t('archi.props.notFilled')}</option>${options(source?.fields ?? [], rule?.sourceFieldId)}</select>
        <select title=${t('archi.props.transform')} @change=${(e: Event) => { const v = value(e) || null; set({ transform: v, argument: v === null || NO_ARGUMENT.includes(v) ? null : v === 'TEMPLATE' && source?.fields?.length ? `{${source.fields[0].name}}` : '' }); }}>
          <option value="" ?selected=${!how}>${t('archi.props.asIs')}</option>${TRANSFORMS.map((x) => html`<option value=${x} ?selected=${x === how}>${t(`archi.transform.${x}` as 'archi.transform.TEMPLATE')}</option>`)}</select>
        ${how && !NO_ARGUMENT.includes(how) ? html`<input style="grid-column:2/-1" placeholder=${t(`archi.transformHint.${how}` as 'archi.transformHint.TEMPLATE')} .value=${rule?.argument ?? ''} @keydown=${keys} @change=${(e: Event) => set({ argument: value(e) })} />` : nothing}</div>`;
    })}`;
}

/** The mapping that takes one model to another, to pick, to make or to edit in place. */
function mappingBetween(host: PropsHost, from: string | undefined, to: string | undefined, current: string | undefined, set: (id: string | null) => void): TemplateResult | typeof nothing {
  const { model: m, run } = host;
  if (!from || !to || (from === to && !current)) return nothing;
  const fits = (m.modelMappings ?? []).filter((x) => (x.sourceModelId === from && x.targetModelId === to) || x.id === current);
  const make = () => {
    const id = `mapping-${Date.now()}`, name = (x: string) => m.models?.find((y) => y.id === x)?.name ?? x;
    run({ kind: 'add-model-mapping', id, name: `${name(from)}To${name(to)}`, sourceId: from, targetId: to });
    set(id);
  };
  return html`<div class="rowx" style="grid-template-columns:1fr auto"><select @change=${(e: Event) => set(value(e) || null)}>
      <option value="" ?selected=${!current}>${t('archi.props.byName')}</option>${options(named(fits), current)}</select>
      <button @click=${make}>${t('archi.props.newMapping')}</button></div>
    ${current ? mappingPanel(host, current) : nothing}`;
}

/** How a use case makes its result out of its input, when a mapping is all it takes. */
export function resultMapping(host: PropsHost, uc: UseCaseRef): TemplateResult | typeof nothing {
  const mine = (uc.steps ?? []).filter((s) => s.modelMappingId);
  if (mine.length) return html`${mine.map((s) => mappingPanel(host, s.modelMappingId!))}`;
  if (!uc.inputModelId || !uc.outputModelId || uc.inputModelId === uc.outputModelId) return nothing;
  return html`<div class="sec"><span>${t('archi.props.resultFromInput')}</span></div>
    ${mappingBetween(host, uc.inputModelId, uc.outputModelId, undefined, (mappingId) => {
      if (mappingId) host.run({ kind: 'add-mapping-step', useCaseId: uc.id, id: `step-${Date.now()}`, mappingId });
    })}`;
}

/** What a scenario can name, and the model with the fields of each: what has happened, how things are, what refuses it. */
interface Nameable { id: string; name: string; modelId?: string }
const nameable = (m: ModuxModel): { events: Nameable[]; aggregates: Nameable[]; rules: Nameable[] } => ({
  events: named(m.boundedContexts.flatMap((c): Nameable[] => [
    ...(c.domainEvents ?? []),
    ...[...(c.applicationEvents ?? []), ...(c.integrationEvents ?? [])].map((e) => ({ id: e.id, name: e.name, modelId: e.payloadModelId })),
  ])),
  aggregates: named(m.aggregates),
  rules: named([...(m.aggregates ?? []), ...(m.entities ?? []), ...(m.valueObjects ?? [])].flatMap((x) => (x.invariants ?? []).map((i) => ({ id: i.id, name: i.name })))),
});

/** Example values, one per line; the fields there are to fill in show while it is empty. */
const examples = (m: ModuxModel, label: string, modelId: string | undefined, current: Record<string, string> | undefined, set: (v: Record<string, string>) => void) => {
  const fields = (m.models ?? []).find((x) => x.id === modelId)?.fields ?? [];
  const parse = (text: string) => Object.fromEntries(text.split('\n').filter((l) => l.indexOf('=') > 0)
    .map((l) => [l.slice(0, l.indexOf('=')).trim(), l.slice(l.indexOf('=') + 1).trim()]));
  return html`<textarea aria-label=${label} title=${t('archi.all.mapHint')} placeholder=${fields.map((f) => `${f.name}=`).join('\n') || t('archi.all.mapHint')}
    .value=${Object.entries(current ?? {}).map(([k, v]) => `${k}=${v}`).join('\n')} @keydown=${(e: KeyboardEvent) => e.stopPropagation()}
    @change=${(e: Event) => set(parse(value(e)))}></textarea>`;
};

/** What a use case must do in concrete cases, in plain words or naming what it talks about. Each one becomes a test, red until written. */
export function scenariosPanel({ model: m, run }: PropsHost, uc: UseCaseRef): TemplateResult {
  const list = uc.scenarios ?? [];
  const set = (id: string, patch: Omit<ScenarioRef, 'id'>) => run({ kind: 'set-use-case-scenario', useCaseId: uc.id, id, ...patch });
  const { events, aggregates, rules } = nameable(m);
  const facts = (s: ScenarioRef, part: 'given' | 'then') => {
    const now = s[part] ?? [], label = t(`archi.scenario.${part}`);
    const save = (next: ScenarioFactRef[]) => set(s.id, { [part]: next });
    const add = (e: Event) => {
      const v = value(e), cut = v.indexOf(':');
      (e.target as HTMLSelectElement).value = '';
      if (cut > 0) save([...now, { [`${v.slice(0, cut)}Id`]: v.slice(cut + 1) }]);
    };
    return html`<label>${label}</label><select aria-label=${label} @change=${add}><option value="">${t('archi.scenario.add')}</option>
        ${group(t('archi.scenario.events'), events, undefined, 'event:')}${group(t('archi.scenario.aggregates'), aggregates, undefined, 'aggregate:')}
        ${part === 'then' ? group(t('archi.scenario.rules'), rules, undefined, 'invariant:') : nothing}</select>
      ${now.map((f, i) => {
        const id = f.eventId ?? f.aggregateId ?? f.invariantId;
        const it = (f.eventId ? events : f.aggregateId ? aggregates : rules).find((x) => x.id === id);
        const name = it?.name ?? id ?? '';
        return html`<div class="rowx fact"><div class="ro">${f.invariantId ? t('archi.scenario.refused', { rule: name }) : f.eventId ? t('archi.scenario.happened', { event: name }) : name}</div>
          <button title=${t('archi.scenario.remove', { name })} @click=${() => save(now.filter((_, k) => k !== i))}>✕</button>
          ${f.invariantId ? nothing : examples(m, `${label} ${name}`, it?.modelId, f.values, (v) => {
            const { values: _, ...rest } = f;
            save(now.map((x, k) => (k === i ? { ...rest, ...(Object.keys(v).length ? { values: v } : {}) } : x)));
          })}</div>`;
      })}`;
  };
  const requirements = m.requirements ?? [];
  const proves = (s: ScenarioRef) => {
    const now = s.requirementIds ?? [];
    if (!requirements.length && !now.length) return nothing;
    const save = (requirementIds: string[]) => set(s.id, { requirementIds });
    const free = requirements.filter((r) => !now.includes(r.id));
    return html`<label>${t('archi.scenario.proves')}</label><select aria-label=${t('archi.scenario.proves')} title=${t('archi.scenario.provesHint')} @change=${(e: Event) => {
        const id = value(e);
        (e.target as HTMLSelectElement).value = '';
        if (id) save([...now, id]);
      }}><option value="">${t('archi.scenario.addRequirement')}</option>${free.map((r) => html`<option value=${r.id}>${requirementTitle(r)}</option>`)}</select>
      ${now.map((id) => {
        const r = requirements.find((x) => x.id === id), name = r ? requirementTitle(r) : id;
        return html`<div class="rowx fact"><div class="ro">${name}</div><button title=${t('archi.scenario.remove', { name })} @click=${() => save(now.filter((x) => x !== id))}>✕</button></div>`;
      })}`;
  };
  // the default name is model content: it is persisted, so it is not translated
  return html`<div class="sec"><span>${t('archi.props.scenarios')}</span>
      <button @click=${() => set(`sc-${Date.now()}`, { name: t('archi.default.scenarioN', { n: list.length + 1 }) })}>${t('archi.props.addScenario')}</button></div>
    ${list.map((s) => html`<div class="rowx step">
      <input .value=${s.name ?? ''} placeholder=${t('archi.props.scenarioName')} @keydown=${keys} @change=${(e: Event) => set(s.id, { name: value(e) })} />
      <button title=${t('archi.props.removeScenario')} @click=${() => run({ kind: 'remove-use-case-scenario', useCaseId: uc.id, id: s.id })}>✕</button>
      <textarea placeholder=${t('archi.props.scenarioText')} .value=${s.text ?? ''} @keydown=${(e: KeyboardEvent) => e.stopPropagation()}
        @change=${(e: Event) => set(s.id, { text: (e.target as HTMLTextAreaElement).value })}></textarea></div>
      ${facts(s, 'given')}
      ${uc.inputModelId ? html`<label>${t('archi.scenario.when')}</label>${examples(m, t('archi.scenario.when'), uc.inputModelId, s.when, (when) => set(s.id, { when }))}` : nothing}
      ${facts(s, 'then')}
      ${uc.outputModelId ? html`<label>${t('archi.scenario.result')}</label>${examples(m, t('archi.scenario.result'), uc.outputModelId, s.result, (result) => set(s.id, { result }))}` : nothing}
      ${proves(s)}`)}
    ${list.length ? nothing : html`<div class="hintx">${t('archi.props.noScenarios')}</div>`}`;
}

const PAGE_TYPES = ['PAGE', 'CRUD', 'FORM', 'DASHBOARD', 'WIZARD'];
/** A file name nobody else has, from the page's name. It stays if the page is renamed later. */
export function layoutFileFor(m: ModuxModel, page: { id: string; name: string }): string {
  const base = page.name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'page';
  const taken = new Set((m.pages ?? []).filter((p) => p.id !== page.id).map((p) => p.layoutFile));
  let file = `${base}.ui.yaml`;
  for (let n = 2; taken.has(file); n++) file = `${base}-${n}.ui.yaml`;
  return file;
}

function pagePanel(host: PropsHost, id: string): TemplateResult {
  const { model: m, run } = host;
  const page = m.pages!.find((p) => p.id === id)!;
  const nodes = flatContent(page.content);
  const wired = nodes.filter((n) => FIRES.includes(n.kind) || LISTS.includes(n.kind));
  const barred = (page.buttons ?? []).filter((b) => b.useCaseId);
  const free = useCases(m).filter((u) => !barred.some((b) => b.useCaseId === u.id) && !nodes.some((n) => n.useCaseId === u.id));
  const queries = named(m.boundedContexts.flatMap((c) => c.queryServices ?? []));
  const formModel = formModelOf(page);
  return html`
    <label>${t('archi.props.pageType')}</label><select @change=${(e: Event) => run({ kind: 'set-page-type', pageId: id, pageType: value(e) })}>
      ${PAGE_TYPES.map((x) => html`<option value=${x} ?selected=${x === (page.type ?? 'PAGE')}>${x}</option>`)}</select>
    ${field(t('archi.props.path'), page.route, (path) => run({ kind: 'set-page-route', pageId: id, path }))}
    ${pick(t('archi.props.viewModel'), named(m.models), page.modelId, (modelId) => run({ kind: 'set-page-model', pageId: id, modelId }))}
    <label>${t('archi.props.drawnBy')}</label><select @change=${(e: Event) => run({ kind: 'set-page-layout', pageId: id, file: value(e) === 'mateu' ? layoutFileFor(m, page) : null })}>
      <option value="modux" ?selected=${!page.layoutFile}>${t('archi.props.drawnByModux')}</option>
      <option value="mateu" ?selected=${!!page.layoutFile}>${t('archi.props.drawnByMateu')}</option></select>
    ${page.layoutFile ? html`<div class="hintx">${t(nodes.some((n) => LISTS.includes(n.kind)) ? 'archi.props.layoutNoLists' : 'archi.props.layoutFile', { file: `specs/ui/${page.layoutFile}` })}</div>` : nothing}
    <div class="sec"><span>${t('archi.props.pageContent')}</span></div>
    ${wired.map((n) => {
      const set = (patch: Parameters<typeof setNode>[2]) => run(setNode({ pageId: id }, n, patch));
      const lists = LISTS.includes(n.kind), isForm = n.kind === 'form';
      const uc = allUseCases(m).find((u) => u.id === n.useCaseId);
      const operations = queries.find((q) => q.id === n.queryServiceId)?.operations ?? [];
      return html`<div class="rowx" style="grid-template-columns:1fr 1fr auto">
        <input placeholder=${t(isForm ? 'archi.props.form' : lists ? 'archi.props.list' : 'archi.props.button')} .value=${(isForm || lists ? n.title : n.label) ?? ''} @keydown=${keys} @change=${(e: Event) => set(isForm || lists ? { title: value(e) || null } : { label: value(e) || null })} />
        ${isForm ? html`<select @change=${(e: Event) => set({ modelId: value(e) || null })}><option value="" ?selected=${!n.modelId}>${t('archi.props.noModel')}</option>${options(named(m.models), n.modelId)}</select>`
          : lists ? html`<select @change=${(e: Event) => { const q = queries.find((x) => x.id === value(e)); set({ queryServiceId: q?.id ?? null, queryOperationId: q?.operations?.[0]?.id ?? null }); }}><option value="" ?selected=${!n.queryServiceId}>${t('archi.props.noQuery')}</option>${options(queries, n.queryServiceId)}</select>`
          : html`<select @change=${(e: Event) => set({ useCaseId: value(e) || null, mappingId: null })}><option value="" ?selected=${!n.useCaseId}>${t('archi.props.firesNothing')}</option>${options(useCases(m), n.useCaseId)}</select>`}
        <button title=${t('archi.props.removePiece')} @click=${() => run({ kind: 'remove-page-component', pageId: id, componentId: n.id })}>✕</button>
        ${lists && operations.length > 1 ? html`<select style="grid-column:2" @change=${(e: Event) => set({ queryOperationId: value(e) || null })}>${options(operations, n.queryOperationId)}</select>` : nothing}</div>
        ${uc ? mappingBetween(host, isForm ? n.modelId : formModel, uc.inputModelId, n.mappingId, (mappingId) => set({ mappingId })) : nothing}`;
    })}
    ${wired.length ? nothing : html`<div class="hintx">${t(page.modelId ? 'archi.props.contentInferred' : 'archi.props.contentEmpty')}</div>`}
    ${nodes.length > wired.length ? html`<div class="hintx">${t('archi.props.otherPieces', { n: nodes.length - wired.length })}</div>` : nothing}
    ${barred.map((b) => html`<div class="rowx" style="grid-template-columns:1fr auto"><div class="ro">${b.label}</div>
      <button title=${t('archi.props.removeButton')} @click=${() => stopFiring({ ...page, content: [] }, b.useCaseId!).forEach(run)}>✕</button></div>`)}
    ${barred.length ? html`<div class="hintx">${t('archi.props.barsNotGenerated')}</div>
      <div class="rowx" style="grid-template-columns:auto 1fr"><button @click=${() => intoContent(m, page).forEach(run)}>${t('archi.props.moveIntoContent')}</button></div>` : nothing}
    ${free.length ? html`<div class="rowx" style="grid-template-columns:1fr"><select @change=${(e: Event) => {
        const useCaseId = value(e); (e.target as HTMLSelectElement).value = '';
        if (useCaseId) fireFrom(m, page, useCaseId).forEach(run);
      }}><option value="">${t('archi.props.addButton')}</option>${options(free)}</select></div>` : nothing}
    ${formModel ? fieldsPanel(host, formModel) : nothing}`;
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
/** A rule an aggregate, an entity or a value object keeps: what must hold, and what is said when it does not. */
export function invariantPanel({ model: m, run }: PropsHost, id: string): TemplateResult | typeof nothing {
  const rule = [...(m.aggregates ?? []), ...(m.entities ?? []), ...(m.valueObjects ?? [])].flatMap((x) => x.invariants ?? []).find((x) => x.id === id);
  if (!rule) return nothing;
  const set = (patch: { expression?: string; errorMessage?: string }) => run({ kind: 'set-invariant-condition', id, expression: rule.expression ?? '', errorMessage: rule.errorMessage ?? '', ...patch });
  return html`${field(t('archi.props.mustHold'), rule.expression, (expression) => set({ expression }), 'total >= 0')}
    ${field(t('archi.props.otherwiseSays'), rule.errorMessage, (errorMessage) => set({ errorMessage }))}`;
}

/** Where a flow splits or joins: whether every branch is taken or one, and when each one is. */
function gatewayPanel({ model: m, run }: PropsHost, id: string): TemplateResult | typeof nothing {
  const gateway = m.workflowGateways?.find((x) => x.id === id);
  if (!gateway) return nothing;
  const names = new Map(catalogEntries(m).map((e) => [e.id, e.label]));
  const [usual, other] = gateway.type === 'SPLIT' ? ['PARALLEL', 'EXCLUSIVE'] : ['ALL', 'ANY'];
  const say = (x: string) => t(`archi.gateway.${x}` as 'archi.gateway.ALL');
  return html`<label>${t('archi.gateway.how')}</label><select @change=${(e: Event) => run({ kind: 'set-gateway-semantics', id, type: value(e) })}>
      ${[usual, other].map((x) => html`<option value=${x} ?selected=${x === (gateway.semantics ?? usual)}>${say(x)}</option>`)}</select>
    ${gateway.semantics !== 'EXCLUSIVE' ? nothing : html`<div class="sec"><span>${t('archi.gateway.when')}</span></div>
      ${(gateway.targetIds ?? []).map((targetId) => html`<div class="rowx" style="grid-template-columns:1fr 1fr"><div class="ro">${names.get(targetId) ?? targetId}</div>
        <input data-branch=${targetId} placeholder=${t('archi.gateway.otherwise')} .value=${gateway.branchConditions?.find((c) => c.targetId === targetId)?.expression ?? ''} @keydown=${keys}
          @change=${(e: Event) => run({ kind: 'set-gateway-branch-condition', id, targetId, text: value(e) })} /></div>`)}
      ${gateway.targetIds?.length ? nothing : html`<div class="hintx">${t('archi.gateway.noBranches')}</div>`}`}`;
}

/** A step of an operation. What it calls, publishes or sets is a line of the diagram; a decision and a loop hold steps. */
function operationStepPanel({ model: m, run, select }: PropsHost, id: string): TemplateResult | typeof nothing {
  const all = operationSteps(m), at = all.find((x) => x.step.id === id);
  if (!at) return nothing;
  const s = at.step, kinds = ['Custom', 'CheckPrecondition', 'If', 'ForEach', ...(at.items.length ? ['RemoveItem'] : [])];
  const set = (patch: Partial<Record<'type' | 'intent' | 'condition' | 'collection' | 'itemVar' | 'value' | 'as', string>>) => run({ kind: 'set-operation-step', id, ...patch });
  const inside = (branch: 'then' | 'else' | 'body', title: string) => html`<div class="sec"><span>${title}</span>
      <button data-branch=${branch} @click=${() => run({ kind: 'add-operation-step', ownerId: id, id: `operation-step-${Date.now()}`, name: t('archi.default.stepN', { n: (s[branch]?.length ?? 0) + 1 }), ...(branch === 'else' ? { branch } : {}) })}>${t('archi.operationStep.add')}</button></div>
    ${(s[branch] ?? []).map((x) => html`<div class="rowx" style="grid-template-columns:1fr auto auto"><div class="ro">${x.name}</div><button @click=${() => select(x.id)}>→</button>
      <button title=${t('archi.useCase.removeStep')} @click=${() => run({ kind: 'remove-operation-step', id: x.id })}>✕</button></div>`)}`;
  return html`<label>${t('archi.operationStep.does')}</label><select data-step-kind @change=${(e: Event) => set({ type: value(e) })}>
      ${[...new Set([...kinds, s.type ?? 'Custom'])].map((k) => html`<option value=${k} ?selected=${k === (s.type ?? 'Custom')}>${t(`archi.stepKind.${k}` as 'archi.stepKind.If')}</option>`)}</select>
    ${at.branch === 'then' || at.branch === 'else' ? html`<label>${t('archi.operationStep.runs')}</label><select @change=${(e: Event) => run({ kind: 'set-operation-step-branch', id, branch: value(e) as 'then' })}>
      ${(['then', 'else'] as const).map((b) => html`<option value=${b} ?selected=${b === at.branch}>${t(`archi.operationStep.${b}`)}</option>`)}</select>` : nothing}
    ${s.type === 'If' || s.type === 'CheckPrecondition' ? field(t('archi.operationStep.condition'), s.condition, (condition) => set({ condition }), 'total > 100') : nothing}
    ${s.type === 'ForEach' ? html`${field(t('archi.operationStep.collection'), s.collection, (collection) => set({ collection }), 'lines')}${field(t('archi.operationStep.itemVar'), s.itemVar, (itemVar) => set({ itemVar }), 'line')}` : nothing}
    ${s.aggregateId && !at.aggregate ? field(t('archi.step.as'), s.as, (as) => set({ as }), t('archi.step.asPlaceholder')) : nothing}
    ${s.type === 'SetField' ? field(t('archi.operationStep.value', { field: s.fieldName ?? '' }), s.value, (v) => set({ value: v })) : nothing}
    ${!s.type || s.type === 'Custom' ? html`<label>${t('archi.operationStep.intent')}</label><textarea placeholder=${t('archi.useCase.stepIntentPlaceholder')} .value=${s.intent ?? ''} @keydown=${(e: KeyboardEvent) => e.stopPropagation()} @change=${(e: Event) => set({ intent: value(e) })}></textarea>` : nothing}
    ${s.type === 'If' ? html`${inside('then', t('archi.operationStep.then'))}${inside('else', t('archi.operationStep.else'))}` : nothing}
    ${s.type === 'ForEach' ? inside('body', t('archi.operationStep.body')) : nothing}`;
}

/** What is specific to this element, or nothing when a name and a description say it all. */
export function specificProps(host: PropsHost, kind: string, id: string): TemplateResult | typeof nothing {
  const { model: m, run } = host;
  if (kind === 'ui-app' && m.uiApps?.some((a) => a.id === id)) {
    const app = m.uiApps.find((a) => a.id === id)!;
    return html`${pick(t('archi.props.viewModel'), named(m.models), app.modelId, (modelId) => run({ kind: 'set-app-model', appId: id, modelId }))}${menuPanel(host, id)}`;
  }
  if (kind === 'page' && m.pages?.some((p) => p.id === id)) return pagePanel(host, id);
  if (kind === 'dns-domain' && m.domains?.some((d) => d.id === id)) return domainPanel(host, id);
  if (kind === 'invariant') return invariantPanel(host, id);
  if (kind === 'gateway') return html`${integrationPolicyPanel(host, id)}`;
  if (kind === 'workflow-step') return workflowStepPanel(host, id);
  if (kind === 'workflow-split' || kind === 'workflow-join') return gatewayPanel(host, id);
  if (kind === 'operation-step') return operationStepPanel(host, id);
  if (kind === 'model-mapping') return mappingPanel(host, id);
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
  const requirement = m.requirements?.find((x) => x.id === id);
  if (requirement) return requirementPanel(host, requirement);
  if (kind === 'am:Requirement') return html`<label></label><button style="justify-self:start" title=${t('archi.req.makeHint')} @click=${() => run({ kind: 'make-requirement', id })}>${t('archi.req.make')}</button>`;
  return nothing;
}
