/**
 * What `modux:validate` finds in the model, next to the canvas and not over it: choosing one shows its
 * element, and what a field with no origin needs can be added from here.
 */
import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t, type MessageKey } from '../i18n/index.js';

/** Add a field to the model that would bring its value. */
export interface FieldFix { field: string; type: string; modelId: string; modelName: string }
/** Say in a custom step what its code does. */
export interface Declaration { useCaseId: string; stepId: string; field: string; id: string; name: string }
export interface Finding {
  ruleId: string; severity: 'ERROR' | 'WARNING' | 'INFO';
  elementType: string; elementId: string; elementName: string | null; message: string; fixes?: FieldFix[]; declares?: Declaration[];
}
export interface FindingsReport { findings: Finding[] }

const LEVELS: [Finding['severity'], MessageKey][] = [['ERROR', 'archi.check.errors'], ['WARNING', 'archi.check.warnings'], ['INFO', 'archi.check.advice']];
const keyOf = (f: FieldFix) => `${f.modelId}/${f.field}`;
const saysOf = (d: Declaration) => `${d.stepId}/${d.field}/${d.id}`;
const DOES: Record<string, MessageKey> = { publishesEventIds: 'archi.check.publishes', changesAggregateIds: 'archi.check.changes', readsIds: 'archi.check.reads' };

@customElement('modux-findings')
export class ModuxFindings extends LitElement {
  static override styles = css`
    :host { position: fixed; left: 0; right: 0; bottom: 0; z-index: 55; font: 13px ui-sans-serif, system-ui; color: #0f172a; }
    .box { background: #fff; border-top: 2px solid #94a3b8; max-height: 38vh; overflow: auto; padding: 8px 16px 12px; box-shadow: 0 -8px 24px #0f172a22; }
    header { display: flex; align-items: center; gap: 8px; } h3 { margin: 0; flex: 1; font-size: 14px; } h4, summary { margin: 10px 0 4px; font-weight: 600; }
    summary { cursor: pointer; }
    .row { padding: 5px 0; border-top: 1px solid #e2e8f0; } .soft { color: #64748b; }
    .ERROR { color: #b91c1c; } .WARNING { color: #b45309; }
    .fixes { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 4px; }
    button { font: inherit; padding: 3px 10px; border: 1px solid #94a3b8; border-radius: 4px; background: #f8fafc; cursor: pointer; } button:disabled { opacity: .55; cursor: default; }
    button.name { border: 0; background: none; padding: 0; font-weight: 600; text-decoration: underline; }`;
  /** Null while Maven works it out. */
  @property({ attribute: false }) report: FindingsReport | null = null;
  /** Whether a model is there to take a field: one derived when generating is not in the files. */
  @property({ attribute: false }) canFix: (fix: FieldFix) => boolean = () => true;
  /** What was added since the report: it says how things were then. */
  @state() private added = new Set<string>();
  protected language = new LanguageController(this);

  override willUpdate(changed: Map<string, unknown>) { if (changed.has('report')) this.added = new Set(); }
  private tell(name: string, detail: unknown = null) { this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true })); }
  private fix(f: FieldFix) { this.added = new Set(this.added).add(keyOf(f)); this.tell('finding-fixed', f); }
  private declareInStep(d: Declaration) { this.added = new Set(this.added).add(saysOf(d)); this.tell('finding-declared', d); }
  private row(f: Finding) {
    const fixes = (f.fixes ?? []).filter((x) => this.added.has(keyOf(x)) || this.canFix(x));
    return html`<div class="row"><button class="name" @click=${() => this.tell('finding-chosen', f.elementId)}>${f.elementName || f.elementId}</button>
      <span class="soft">${f.ruleId}</span><div>${f.message}</div>
      ${fixes.length ? html`<div class="fixes">${fixes.map((x) => { const done = this.added.has(keyOf(x)); return html`<button ?disabled=${done} @click=${() => this.fix(x)}>${
        done ? t('archi.check.added', { field: x.field, model: x.modelName }) : t('archi.check.add', { field: x.field, model: x.modelName })}</button>`; })}</div>` : nothing}
      ${f.declares?.length ? html`<div class="fixes">${f.declares.map((d) => html`<button ?disabled=${this.added.has(saysOf(d))} @click=${() => this.declareInStep(d)}>${
        t(this.added.has(saysOf(d)) ? 'archi.check.declared' : DOES[d.field], { name: d.name })}</button>`)}</div>` : nothing}</div>`;
  }
  override render() {
    const all = this.report?.findings;
    return html`<div class="box" role="region" aria-label=${t('archi.check.title')}>
      <header><h3>${t('archi.check.title')}</h3>${this.added.size ? html`<span class="soft">${t('archi.check.stale')}</span>` : nothing}
        <button ?disabled=${!all} @click=${() => this.tell('check-requested')}>${t('archi.check.again')}</button>
        <button @click=${() => this.tell('findings-closed')}>${t('archi.changes.close')}</button></header>
      ${!all ? html`<p>${t('archi.check.working')}</p>` : !all.length ? html`<p>${t('archi.check.none')}</p>` : LEVELS.map(([level, title]) => {
        const of = all.filter((f) => f.severity === level);
        if (!of.length) return nothing;
        return level === 'INFO' ? html`<details><summary>${t(title)} (${of.length})</summary>${of.map((f) => this.row(f))}</details>`
          : html`<h4 class=${level}>${t(title)} (${of.length})</h4>${of.map((f) => this.row(f))}`;
      })}</div>`;
  }
}
