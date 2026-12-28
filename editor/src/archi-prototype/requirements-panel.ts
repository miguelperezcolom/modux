/**
 * What is asked for: a functional analysis, with its requirements and its use cases, and each
 * requirement with what resolves it. Every edit is one of the commands that work on any element.
 */
import { html, nothing, type TemplateResult } from 'lit';
import type { FunctionalAnalysisRef, HlaRef, RequirementRef } from '../model.js';
import { t } from '../i18n/index.js';
import { catalogEntries } from './catalog.js';
import type { PropsHost } from './element-props.js';
import { allUseCases } from './page-content.js';
import { proofsOf, requirementTitle, resolversOf } from './lifecycle.js';
import './lifecycle-panel.js';

export { requirementTitle, resolversOf };

const value = (e: Event) => (e.target as HTMLInputElement).value;
const quiet = (e: KeyboardEvent) => { e.stopPropagation(); if (e.key === 'Enter' && !(e.target instanceof HTMLTextAreaElement)) (e.target as HTMLElement).blur(); };

/** Chooses an element by writing part of its name. */
const chooser = (id: string, label: string, list: { id: string; label: string }[], choose: (id: string) => void) => html`
  <input aria-label=${label} placeholder=${label} list=${id} style="grid-column:1/-1" @keydown=${quiet} @change=${(e: Event) => {
    const found = list.find((x) => x.label === value(e));
    if (!found) return; // what was written stays, to be put right
    (e.target as HTMLInputElement).value = '';
    choose(found.id);
  }} /><datalist id=${id}>${list.map((x) => html`<option value=${x.label}></option>`)}</datalist>`;

/** The same name twice says which is which: by what each one is, or by its id when that is the same too. */
const told = (list: { id: string; label: string; kind?: string }[], kindLabel = (kind: string) => kind) => {
  const groups = new Map<string, Map<string | undefined, number>>();
  for (const { label, kind } of list) {
    const group = groups.get(label) ?? new Map<string | undefined, number>();
    group.set(kind, (group.get(kind) ?? 0) + 1);
    groups.set(label, group);
  }
  return list.map(x => {
    const group = groups.get(x.label)!;
    const uniqueKind = group.get(x.kind) === 1;
    if (group.size === 1 && uniqueKind) return x;
    return { ...x, label: `${x.label} (${x.kind && uniqueKind ? kindLabel(x.kind) : x.id})` };
  }).sort((a, b) => a.label.localeCompare(b.label));
};

export function requirementPanel({ model: m, run, select, kindLabel }: PropsHost, r: RequirementRef): TemplateResult {
  const set = (field: string) => (e: Event) => run({ kind: 'set-element-field', type: 'requirements', id: r.id, path: [field], value: value(e).trim() || undefined });
  const text = (field: 'code' | 'category' | 'criterion' | 'evidence', placeholder: string) => html`<label>${t(`archi.req.${field}`)}</label>
    <input aria-label=${t(`archi.req.${field}`)} .value=${r[field] ?? ''} placeholder=${placeholder} @keydown=${quiet} @change=${set(field)} />`;
  const { said, drawn, proving } = resolversOf(m, r), proofs = proofsOf(m, r);
  const catalog = catalogEntries(m), label = (id: string) => catalog.find((c) => c.id === id)?.label ?? id;
  const others = told(catalog.filter((c) => c.id !== r.id && !said.includes(c.id) && !['note', 'area', 'model-field'].includes(c.kind) && c.renameType !== 'requirement'), kindLabel);
  return html`<modux-lifecycle scope="requirement" .selected=${r.id} .model=${m} .choose=${select}></modux-lifecycle>
    ${text('code', 'RF-07')}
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

/** What a document asks for, a requirement per line: `RF-01. The manager lends a tool` has its code apart, and says its kind. */
export function requirementsIn(text: string): { name: string; code?: string; kind?: 'NON_FUNCTIONAL' }[] {
  return text.split('\n').map((line) => line.replace(/^\s*(?:[-*•]\s+)?/, '').replace(/\*\*/g, '').trim()).filter(Boolean).map((line) => {
    const [, code, name] = /^([A-Z]{1,6}[-_ ]?\d+(?:\.\d+)*)\s*[.:)–—-]+\s+(.+)$/.exec(line) ?? [];
    return code ? { name, code, ...(/^(RNF|NFR)/.test(code) ? { kind: 'NON_FUNCTIONAL' as const } : {}) } : { name: line };
  });
}
let last = 0;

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
  const ask = (text: string) => {
    for (const { name, code, kind } of requirementsIn(text)) {
      const id = `req-${(last = Math.max(Date.now(), last + 1))}`;
      run({ kind: 'add-element', type: 'requirements', id, name });
      if (code) run({ kind: 'set-element-field', type: 'requirements', id, path: ['code'], value: code });
      if (kind) run({ kind: 'set-element-field', type: 'requirements', id, path: ['kind'], value: kind });
      refer('requirementIds', id);
    }
  };
  const adder = (label: string, on: (e: Event) => void) => html`<input aria-label=${label} placeholder=${label} style="grid-column:1/-1" @keydown=${quiet} @change=${on} />`;
  const requirements = m.requirements ?? [], useCases = allUseCases(m);
  const byRequirement = new Map(requirements.map(r => [r.id, r]));
  const byCase = new Map(useCases.map(u => [u.id, u]));
  const owners = new Map(m.boundedContexts.flatMap(c => (c.useCases ?? []).map(u => [u.id, c.name] as const)));
  const rows = (ids: string[], field: string, show: (id: string) => { name: string; note: string }) => ids.map((id) => {
    const { name, note } = show(id);
    return html`<div class="rowx" style="grid-template-columns:1fr auto auto"><button class="ro" style="text-align:left" @click=${() => select(id)}>${name}</button>
      <span class="kind">${note}</span><button title=${t('archi.af.takeOut', { name })} @click=${() => refer(field, id, 'remove-reference')}>✕</button></div>`;
  });
  const free = (list: { id: string; name: string }[], taken: string[]) => {
    const used = new Set(taken);
    return told(list.filter(x => !used.has(x.id)).map(x => ({ id: x.id, label: x.name })));
  };
  const freeRequirements = free(requirements.map(r => ({ id: r.id, name: requirementTitle(r) })), a.requirementIds);
  const freeCases = free(useCases, a.useCaseIds);
  return html`<modux-lifecycle scope="analysis" .selected=${a.id} .model=${m} .choose=${select}></modux-lifecycle>
    ${prose('objective')}${prose('outOfScope')}${prose('source')}
    <div class="sec"><span>${t('archi.af.requirements')}</span></div>
    ${rows(a.requirementIds, 'requirementIds', (id) => {
      const r = byRequirement.get(id);
      if (!r) return { name: id, note: '' };
      const { said, drawn, proving } = resolversOf(m, r), n = said.length + drawn.length + proving.length;
      return { name: requirementTitle(r), note: `${t(`archi.req.${r.kind}`)} · ${n ? t('archi.af.resolvedBy', { n }) : t('archi.af.unresolved')}` };
    })}
    <input aria-label=${t('archi.af.newRequirement')} placeholder=${t('archi.af.newRequirement')} title=${t('archi.af.pasteHint')} style="grid-column:1/-1" @keydown=${quiet}
      @change=${(e: Event) => { ask(value(e)); (e.target as HTMLInputElement).value = ''; }}
      @paste=${(e: ClipboardEvent) => { const list = e.clipboardData?.getData('text') ?? ''; if (list.trim().includes('\n')) { e.preventDefault(); ask(list); } }} />
    ${freeRequirements.length
      ? chooser(`reqs-${a.id}`, t('archi.af.addRequirement'), freeRequirements, (id) => refer('requirementIds', id)) : nothing}
    <div class="sec"><span>${t('archi.af.useCases')}</span></div>
    ${rows(a.useCaseIds, 'useCaseIds', (id) => ({
      name: byCase.get(id)?.name ?? id,
      note: owners.get(id) ?? t('archi.af.notDesigned'),
    }))}
    ${adder(t('archi.af.newUseCase'), create('useCases', 'useCaseIds', 'uc'))}
    ${freeCases.length ? chooser(`ucs-${a.id}`, t('archi.af.addUseCase'), freeCases, (id) => refer('useCaseIds', id)) : nothing}`;
}

/** A design: what it answers, the views it is told over, in order, and the decisions behind it. */
export function hlaPanel({ model: m, run, select, views, openView }: PropsHost, h: HlaRef): TemplateResult {
  const set = (field: string, next: unknown) => run({ kind: 'set-element-field', type: 'hlas', id: h.id, path: [field], value: next });
  const list = (title: string, add: string, field: 'analysisIds' | 'decisionIds', all: { id: string; name: string }[]) => {
    const refer = (kind: 'add-reference' | 'remove-reference', id: string) => run({ kind, type: 'hlas', id: h.id, field, value: id });
    const free = told(all.filter((x) => !h[field].includes(x.id)).map((x) => ({ id: x.id, label: x.name })));
    return html`<div class="sec"><span>${title}</span></div>
      ${h[field].map((id) => {
        const name = all.find((x) => x.id === id)?.name ?? id;
        return html`<div class="rowx fact"><button class="ro" style="text-align:left" @click=${() => select(id)}>${name}</button>
          <button title=${t('archi.scenario.remove', { name })} @click=${() => refer('remove-reference', id)}>✕</button></div>`;
      })}
      ${free.length ? chooser(`${field}-${h.id}`, add, free, (id) => refer('add-reference', id)) : h[field].length ? nothing : html`<div class="hintx">${t('archi.hla.noneInModel')}</div>`}`;
  };
  const save = (next: HlaRef['views']) => set('views', next.length ? next : undefined);
  const free = told((views ?? []).filter((v) => !h.views.some((x) => x.view === v.file)).map((v) => ({ id: v.file, label: v.name })));
  return html`<modux-lifecycle scope="design" .selected=${h.id} .model=${m} .choose=${select}
      .views=${views} .openView=${openView}></modux-lifecycle>
    <label>${t('archi.hla.summary')}</label>
    <textarea aria-label=${t('archi.hla.summary')} .value=${h.summary ?? ''} @keydown=${quiet} @change=${(e: Event) => set('summary', value(e).trim() || undefined)}></textarea>
    <details style="grid-column:1/-1">
      <summary style="cursor:pointer">${t('archi.hla.print')} · A4</summary>
      <p>mvn modux:hla · docs/hla/*.html</p>
      ${([['TOGAF', 'HLA · TOGAF'], ['ISO_42010', 'HLA · ISO/IEC/IEEE 42010'], ['ISO_21502', 'Project · ISO 21502'], ['ISO_29148', 'AF · ISO/IEC/IEEE 29148'], ['ARC42', 'DT · arc42'], ['LIFECYCLE', 'ISO 12207 · 15289 · 25010']] as const).map(([key, label]) => {
        const active = h.reviewProfiles?.length ? h.reviewProfiles : ['TOGAF'];
        return html`<label style="display:block"><input type="checkbox" style="width:auto" .checked=${active.includes(key)}
          ?disabled=${active.length === 1 && active.includes(key)}
          @change=${(e: Event) => set('reviewProfiles', (e.target as HTMLInputElement).checked
            ? [...active, key] : active.filter(x => x !== key))}> ${label}</label>`;
      })}
      ${(['revision', 'stakeholders', 'constraints', 'baseline', 'target', 'gaps', 'roadmap', 'risks', 'governance', 'runtimeNotes', 'acceptance', 'maintenance', 'retirement'] as const).map(field =>
        html`<label style="display:block">${t(`archi.hla.${field}`)}
          <textarea style="width:100%" .value=${h[field] ?? ''} @keydown=${quiet}
            @change=${(e: Event) => set(field, value(e).trim() || undefined)}></textarea></label>`)}
    </details>
    ${list(t('archi.hla.answers'), t('archi.hla.addAnalysis'), 'analysisIds', m.functionalAnalyses ?? [])}
    <div class="sec"><span>${t('archi.hla.views')}</span></div>
    ${h.views.map((shown, i) => {
      const view = views?.find((v) => v.file === shown.view), name = view?.name ?? shown.view;
      const up = () => { const next = [...h.views]; [next[i - 1], next[i]] = [next[i], next[i - 1]]; save(next); };
      return html`<div class="rowx" style="grid-template-columns:1fr auto auto">
        <button class="ro" style="text-align:left" title=${shown.view} ?disabled=${!view} @click=${() => view && openView?.(view.path)}>${name}</button>
        <button title=${t('archi.hla.up', { name })} ?disabled=${!i} @click=${up}>↑</button>
        <button title=${t('archi.scenario.remove', { name })} @click=${() => save(h.views.filter((_, k) => k !== i))}>✕</button></div>
        ${views && !view ? html`<div class="hintx">${t('archi.hla.gone')}</div>` : nothing}
        <input style="grid-column:1/-1" aria-label=${t('archi.hla.comment', { name })} placeholder=${t('archi.hla.commentHint')} .value=${shown.comment ?? ''} @keydown=${quiet}
          @change=${(e: Event) => { const comment = value(e).trim(); save(h.views.map((x, k) => (k === i ? { view: x.view, ...(comment ? { comment } : {}) } : x))); }} />`;
    })}
    ${free.length ? chooser(`views-${h.id}`, t('archi.hla.addView'), free, (view) => save([...h.views, { view }])) : nothing}
    ${list(t('archi.hla.decisions'), t('archi.hla.addDecision'), 'decisionIds', m.decisions ?? [])}`;
}
