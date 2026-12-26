/**
 * What is asked for: a functional analysis, with its requirements and its use cases, and each
 * requirement with what resolves it. Every edit is one of the commands that work on any element.
 */
import { html, nothing, type TemplateResult } from 'lit';
import type { FunctionalAnalysisRef, ModuxModel, RequirementRef } from '../model.js';
import { t } from '../i18n/index.js';
import { catalogEntries } from './catalog.js';
import type { PropsHost } from './element-props.js';
import { allUseCases } from './page-content.js';

const value = (e: Event) => (e.target as HTMLInputElement).value;
const quiet = (e: KeyboardEvent) => { e.stopPropagation(); if (e.key === 'Enter' && !(e.target instanceof HTMLTextAreaElement)) (e.target as HTMLElement).blur(); };

export const requirementTitle = (r: RequirementRef): string => (r.code ? `${r.code} · ${r.name}` : r.name);

/** The use cases with a scenario that proves it, and those scenarios. */
const proofsOf = (m: ModuxModel, r: RequirementRef) => allUseCases(m).flatMap((u) =>
  (u.scenarios ?? []).filter((s) => s.requirementIds?.includes(r.id)).map((s) => ({ useCaseId: u.id, name: `${u.name}: ${s.name ?? s.id}` })));

/** What resolves a requirement: what it says, what is drawn as realizing it, and the use cases that prove it. */
export const resolversOf = (m: ModuxModel, r: RequirementRef): { said: string[]; drawn: string[]; proving: string[] } => {
  const said = r.resolvedByIds;
  const drawn = (m.archimateRelations ?? []).filter((x) => x.type === 'realization' && x.targetId === r.id && !said.includes(x.sourceId)).map((x) => x.sourceId);
  return { said, drawn, proving: [...new Set(proofsOf(m, r).map((p) => p.useCaseId))].filter((id) => !said.includes(id) && !drawn.includes(id)) };
};

/** Chooses an element by writing part of its name. */
const chooser = (id: string, label: string, list: { id: string; label: string }[], choose: (id: string) => void) => html`
  <input aria-label=${label} placeholder=${label} list=${id} style="grid-column:1/-1" @keydown=${quiet} @change=${(e: Event) => {
    const found = list.find((x) => x.label === value(e));
    (e.target as HTMLInputElement).value = '';
    if (found) choose(found.id);
  }} /><datalist id=${id}>${list.map((x) => html`<option value=${x.label}></option>`)}</datalist>`;

/** The same name twice says which is which. */
const told = (list: { id: string; label: string }[]) =>
  list.map((x) => (list.some((o) => o.id !== x.id && o.label === x.label) ? { ...x, label: `${x.label} (${x.id})` } : x)).sort((a, b) => a.label.localeCompare(b.label));

export function requirementPanel({ model: m, run, select }: PropsHost, r: RequirementRef): TemplateResult {
  const set = (field: string) => (e: Event) => run({ kind: 'set-element-field', type: 'requirements', id: r.id, path: [field], value: value(e).trim() || undefined });
  const text = (field: 'code' | 'category' | 'criterion' | 'evidence', placeholder: string) => html`<label>${t(`archi.req.${field}`)}</label>
    <input aria-label=${t(`archi.req.${field}`)} .value=${r[field] ?? ''} placeholder=${placeholder} @keydown=${quiet} @change=${set(field)} />`;
  const { said, drawn, proving } = resolversOf(m, r), proofs = proofsOf(m, r);
  const catalog = catalogEntries(m), label = (id: string) => catalog.find((c) => c.id === id)?.label ?? id;
  const others = told(catalog.filter((c) => c.id !== r.id && !said.includes(c.id) && !['note', 'area', 'model-field'].includes(c.kind) && c.renameType !== 'requirement'));
  return html`${text('code', 'RF-07')}
    <label>${t('archi.req.kind')}</label><select aria-label=${t('archi.req.kind')} @change=${set('kind')}>
      ${(['FUNCTIONAL', 'NON_FUNCTIONAL'] as const).map((k) => html`<option value=${k} ?selected=${k === r.kind}>${t(`archi.req.${k}`)}</option>`)}</select>
    ${r.kind === 'NON_FUNCTIONAL' ? text('category', t('archi.req.categoryHint')) : nothing}
    ${text('criterion', t('archi.req.criterionHint'))}
    ${text('evidence', t('archi.req.evidenceHint'))}
    <div class="sec"><span>${t('archi.req.resolvedBy')}</span></div>
    ${said.map((id) => html`<div class="rowx fact"><button class="ro" style="text-align:left" @click=${() => select(id)}>${label(id)}</button>
      <button title=${t('archi.scenario.remove', { name: label(id) })} @click=${() => run({ kind: 'remove-reference', type: 'requirements', id: r.id, field: 'resolvedByIds', value: id })}>✕</button></div>`)}
    ${drawn.map((id) => html`<div class="rowx fact"><button class="ro" style="text-align:left" @click=${() => select(id)}>${label(id)}</button><span class="kind">${t('archi.req.drawn')}</span></div>`)}
    ${proving.map((id) => html`<div class="rowx fact"><button class="ro" style="text-align:left" @click=${() => select(id)}>${label(id)}</button><span class="kind">${t('archi.req.byScenario')}</span></div>`)}
    ${said.length + drawn.length + proving.length ? nothing : html`<div class="hintx">${t('archi.req.unresolved')}</div>`}
    ${chooser(`resolvers-${r.id}`, t('archi.req.addResolver'), others, (id) => run({ kind: 'add-reference', type: 'requirements', id: r.id, field: 'resolvedByIds', value: id }))}
    <div class="sec"><span>${t('archi.req.provenBy')}</span></div>
    ${proofs.map((p) => html`<button class="ro" style="text-align:left;grid-column:1/-1" @click=${() => select(p.useCaseId)}>${p.name}</button>`)}
    <div class="hintx">${t(proofs.length ? 'archi.req.provenHint' : 'archi.req.unproven')}</div>`;
}

export function analysisPanel({ model: m, run, select }: PropsHost, a: FunctionalAnalysisRef): TemplateResult {
  const prose = (field: 'objective' | 'outOfScope' | 'source') => html`<label>${t(`archi.af.${field}`)}</label>
    <textarea aria-label=${t(`archi.af.${field}`)} .value=${a[field] ?? ''} @keydown=${quiet}
      @change=${(e: Event) => run({ kind: 'set-element-field', type: 'functionalAnalyses', id: a.id, path: [field], value: value(e).trim() || undefined })}></textarea>`;
  const refer = (field: string, id: string, kind: 'add-reference' | 'remove-reference' = 'add-reference') => run({ kind, type: 'functionalAnalyses', id: a.id, field, value: id });
  /** Writes a new one by its name, already in the analysis. */
  const create = (type: string, field: string, prefix: string) => (e: Event) => {
    const name = value(e).trim(), id = `${prefix}-${Date.now()}`;
    (e.target as HTMLInputElement).value = '';
    if (!name) return;
    run({ kind: 'add-element', type, id, name });
    refer(field, id);
  };
  const adder = (label: string, on: (e: Event) => void) => html`<input aria-label=${label} placeholder=${label} style="grid-column:1/-1" @keydown=${quiet} @change=${on} />`;
  const requirements = m.requirements ?? [], useCases = allUseCases(m);
  const rows = (ids: string[], field: string, show: (id: string) => { name: string; note: string }) => ids.map((id) => {
    const { name, note } = show(id);
    return html`<div class="rowx" style="grid-template-columns:1fr auto auto"><button class="ro" style="text-align:left" @click=${() => select(id)}>${name}</button>
      <span class="kind">${note}</span><button title=${t('archi.af.takeOut', { name })} @click=${() => refer(field, id, 'remove-reference')}>✕</button></div>`;
  });
  const free = (list: { id: string; name: string }[], taken: string[]) => told(list.filter((x) => !taken.includes(x.id)).map((x) => ({ id: x.id, label: x.name })));
  return html`${prose('objective')}${prose('outOfScope')}${prose('source')}
    <div class="sec"><span>${t('archi.af.requirements')}</span></div>
    ${rows(a.requirementIds, 'requirementIds', (id) => {
      const r = requirements.find((x) => x.id === id);
      if (!r) return { name: id, note: '' };
      const { said, drawn, proving } = resolversOf(m, r), n = said.length + drawn.length + proving.length;
      return { name: requirementTitle(r), note: `${t(`archi.req.${r.kind}`)} · ${n ? t('archi.af.resolvedBy', { n }) : t('archi.af.unresolved')}` };
    })}
    ${adder(t('archi.af.newRequirement'), create('requirements', 'requirementIds', 'req'))}
    ${free(requirements.map((r) => ({ id: r.id, name: requirementTitle(r) })), a.requirementIds).length
      ? chooser(`reqs-${a.id}`, t('archi.af.addRequirement'), free(requirements.map((r) => ({ id: r.id, name: requirementTitle(r) })), a.requirementIds), (id) => refer('requirementIds', id)) : nothing}
    <div class="sec"><span>${t('archi.af.useCases')}</span></div>
    ${rows(a.useCaseIds, 'useCaseIds', (id) => ({
      name: useCases.find((u) => u.id === id)?.name ?? id,
      note: m.boundedContexts.find((c) => c.useCases?.some((u) => u.id === id))?.name ?? t('archi.af.notDesigned'),
    }))}
    ${adder(t('archi.af.newUseCase'), create('useCases', 'useCaseIds', 'uc'))}
    ${free(useCases, a.useCaseIds).length ? chooser(`ucs-${a.id}`, t('archi.af.addUseCase'), free(useCases, a.useCaseIds), (id) => refer('useCaseIds', id)) : nothing}`;
}
