/** The system as Event Modeling tells it, next to the canvas. Only to be read: it is worked out from the model. */
import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t } from '../i18n/index.js';
import { rootDef } from '../store/schema.js';
import type { ModelStore } from '../store/store.js';
import { timeline, type Slice, type Sticky } from '../store/timeline.js';
import { typeLabel } from './all-fields.js';
import type { Finding, FindingsReport } from './findings-panel.js';

@customElement('modux-timeline')
export class ModuxTimeline extends LitElement {
  static override styles = css`
    :host { position: fixed; left: 0; right: 0; bottom: 0; z-index: 55; font: 12px ui-sans-serif, system-ui; color: #0f172a; }
    .box { background: #fff; border-top: 2px solid #94a3b8; max-height: 72vh; display: flex; flex-direction: column; padding: 8px 16px 12px; box-shadow: 0 -8px 24px #0f172a22; }
    header { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding-bottom: 8px; font-size: 13px; } h3 { margin: 0; font-size: 14px; } .grow { flex: 1; }
    .soft { color: #64748b; } .gap { color: #b91c1c; }
    .scroll { overflow: auto; } table { border-collapse: separate; border-spacing: 0; }
    th, td { border-bottom: 1px solid #cbd5e1; padding: 6px; vertical-align: top; background: #fff; } td { min-width: 150px; max-width: 190px; border-right: 1px dashed #e2e8f0; }
    th { position: sticky; left: 0; z-index: 1; text-align: left; width: 96px; min-width: 96px; border-right: 1px solid #cbd5e1; color: #475569; }
    .note { display: block; box-sizing: border-box; width: 100%; text-align: left; font: inherit; color: inherit; border: 1px solid; border-radius: 3px; padding: 5px 7px; margin-bottom: 5px; cursor: pointer; overflow-wrap: anywhere; }
    .note:disabled { cursor: default; } .note b { display: block; } .note small { display: block; color: #475569; }
    .start { background: #f8fafc; border-color: #94a3b8; } .command { background: #bfdbfe; border-color: #1d4ed8; } .read { background: #bbf7d0; border-color: #15803d; }
    .automation { background: #e9d5ff; border-color: #7e22ce; } .leaves { background: #fdba74; border-color: #c2410c; } .hears { background: #fff7ed; border-color: #c2410c; border-style: dashed; }
    p { margin: 8px 0 0; } p.gap { margin: 0 0 5px; } header button, select, p button { font: inherit; padding: 3px 10px; border: 1px solid #94a3b8; border-radius: 4px; background: #f8fafc; cursor: pointer; }
    button:focus-visible { outline: 2px solid #2563eb; outline-offset: 1px; }`;
  @property({ attribute: false }) store!: ModelStore;
  /** Changes with the model: the store is always the same one. */
  @property({ attribute: false }) version: unknown;
  /** What the check said: not asked (undefined), working (null) or its answer. */
  @property({ attribute: false }) report: FindingsReport | null | undefined;
  @state() private context = '';
  /** The model the report talks about. */
  private checked: unknown;
  protected language = new LanguageController(this);

  override willUpdate(changed: Map<string, unknown>) { if (changed.has('report')) this.checked = this.version; }
  private tell(name: string, detail: unknown = null) { this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true })); }

  private note(x: Sticky, look: string, ...more: (string | false | undefined)[]) {
    const fields = x.fields.length ? x.fields.join(', ') : '';
    return html`<button class="note ${look}" ?disabled=${!x.id} title=${fields} @click=${() => this.tell('timeline-chosen', x.id)}><b>${x.name}</b>
      ${more.filter(Boolean).map((m) => html`<small>${m}</small>`)}${fields ? html`<small>${x.fields.length > 6 ? `${x.fields.slice(0, 6).join(', ')}…` : fields}</small>` : nothing}</button>`;
  }
  private kind = (x: Sticky) => typeLabel(rootDef(x.type) ?? x.type);
  private what(s: Slice, gaps: Finding[]) {
    return html`${this.note(s.what, s.kind, this.kind(s.what), s.from.length > 0 && t('archi.timeline.from', { names: s.from.map((x) => x.name).join(', ') }))}
      ${gaps.map((f) => html`<p class="gap">⚠ ${f.message}</p>`)}`;
  }

  override render() {
    const { slices, loose } = timeline(this.store);
    const contexts = this.store.all('boundedContexts');
    const context = contexts.some((c) => c.id === this.context) ? this.context : '';
    const shown = slices.filter((s) => !context || s.contextId === context);
    const gaps = (this.report?.findings ?? []).filter((f) => f.ruleId === 'field-without-source');
    const placed = new Set(shown.flatMap((s) => s.elements)), elsewhere = context ? [] : gaps.filter((f) => !placed.has(f.elementId));
    const left = new Set(slices.flatMap((s) => s.leaves.map((e) => e.id ?? e.name)));
    // one lane for the events of each context, and one for those of none
    const lanes = [...contexts.map((c) => ({ id: c.id as string | undefined, name: `${t('archi.timeline.events')} · ${c.name ?? c.id}` })), { id: undefined, name: t('archi.timeline.otherEvents') }]
      .filter((l) => shown.some((s) => [...s.leaves, ...s.hears].some((e) => e.contextId === l.id)));
    return html`<div class="box" role="region" aria-label=${t('archi.toolbar.timeline')}>
      <header><h3>${t('archi.toolbar.timeline')}</h3>
        ${contexts.length > 1 ? html`<select aria-label=${t('archi.timeline.context')} @change=${(e: Event) => (this.context = (e.target as HTMLSelectElement).value)}>
          <option value="" ?selected=${!context}>${t('archi.timeline.all')}</option>${contexts.map((c) => html`<option value=${c.id} ?selected=${c.id === context}>${c.name ?? c.id}</option>`)}</select>` : nothing}
        <button ?disabled=${this.report === null} @click=${() => this.tell('timeline-check')}>${t(this.report === null ? 'archi.timeline.checking' : 'archi.timeline.checkFields')}</button>
        ${this.report ? html`<span class=${gaps.length ? 'gap' : 'soft'}>${t('archi.timeline.gaps', { n: String(gaps.length) })}</span>
          ${gaps.length ? html`<button @click=${() => this.tell('timeline-findings')}>${t('archi.timeline.fix')}</button>` : nothing}
          ${this.checked !== this.version ? html`<span class="soft">${t('archi.timeline.stale')}</span>` : nothing}` : nothing}
        <span class="grow"></span><button @click=${() => this.tell('timeline-closed')}>${t('archi.changes.close')}</button></header>
      ${shown.length ? html`<div class="scroll"><table>
        <tr><th scope="row">${t('archi.timeline.starts')}</th>${shown.map((s) => html`<td>${s.starters.length || s.kind === 'automation'
          ? s.starters.map((x) => this.note(x, 'start', this.kind(x), x.when.length > 0 && t('archi.timeline.when', { events: x.when.join(', ') })))
          : html`<span class="soft">${t('archi.timeline.nobody')}</span>`}</td>`)}</tr>
        <tr><th scope="row">${t('archi.timeline.does')}</th>${shown.map((s) => html`<td>${this.what(s, gaps.filter((f) => s.elements.includes(f.elementId)))}</td>`)}</tr>
        ${lanes.map((l) => html`<tr><th scope="row">${l.name}</th>${shown.map((s) => html`<td>
          ${s.hears.filter((e) => e.contextId === l.id).map((e) => this.note(e, 'hears', t('archi.timeline.hears'), !e.id ? t('archi.timeline.undeclared') : !left.has(e.id) && t('archi.timeline.unleft')))}
          ${s.leaves.filter((e) => e.contextId === l.id).map((e) => this.note(e, 'leaves', t('archi.timeline.leaves'), !e.id && t('archi.timeline.undeclared')))}</td>`)}</tr>`)}
      </table></div>` : html`<p class="soft">${t('archi.timeline.empty')}</p>`}
      ${loose.length && !context ? html`<p>${t('archi.timeline.loose')}: ${loose.map((e) => html`<button @click=${() => this.tell('timeline-chosen', e.id)}>${e.name}</button> `)}</p>` : nothing}
      ${elsewhere.length ? html`<p class="gap">${t('archi.timeline.elsewhere')}: ${elsewhere.map((f) => `${f.elementName || f.elementId}: ${f.message}`).join(' ')}</p>` : nothing}
    </div>`;
  }
}
