/**
 * What changed in the system since its last release: what breaks and for whom. Accepting says why and
 * who agreed, in a record next to the model; a version is closed when nothing is left to accept.
 */
import './itil-panel.js';
import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t, type MessageKey } from '../i18n/index.js';

const rolloutFields = ['migration', 'deployment', 'rollback', 'verificationEvidence'] as const;
type Rollout = Partial<Record<typeof rolloutFields[number], string>>;

export interface SystemChange { level: 'BREAKING' | 'NEEDS_DEFAULT' | 'SAFE'; key: string; affects: string[]; acceptedIn?: string | null; missingRollout?: string[] }
export interface ChangesReport { baseline: string | null; items: SystemChange[] }
/** The record that accepts some changes: `changes/<name>.yaml`. */
export interface Acceptance extends Rollout { name: string; title: string; why: string; approvedBy: string[]; accepts: string[] }

const LEVELS: [SystemChange['level'], MessageKey][] = [['BREAKING', 'archi.changes.breaking'], ['NEEDS_DEFAULT', 'archi.changes.needsDefault'], ['SAFE', 'archi.changes.safe']];

@customElement('modux-changes')
export class ModuxChanges extends LitElement {
  static override styles = css`
    :host { position: fixed; inset: 0; z-index: 60; display: grid; place-items: center; background: #0f172a66; font: 13px ui-sans-serif, system-ui; color: #0f172a; }
    .box { background: #fff; border-radius: 8px; width: min(720px, 92vw); max-height: 86vh; overflow: auto; padding: 16px 20px; box-shadow: 0 12px 40px #0f172a55; }
    header { display: flex; align-items: baseline; gap: 10px; } h3 { margin: 0; flex: 1; } h4 { margin: 14px 0 6px; }
    .row { display: grid; grid-template-columns: 20px 1fr; gap: 6px; padding: 4px 0; border-top: 1px solid #e2e8f0; } .soft { color: #64748b; }
    .BREAKING { color: #b91c1c; } .NEEDS_DEFAULT { color: #b45309; }
    form { display: grid; gap: 6px; margin-top: 14px; border-top: 1px solid #cbd5e1; padding-top: 12px; }
    input:not([type]), textarea { font: inherit; padding: 5px 7px; border: 1px solid #94a3b8; border-radius: 4px; }
    button { font: inherit; padding: 5px 12px; border: 1px solid #94a3b8; border-radius: 4px; background: #f8fafc; cursor: pointer; } button:disabled { opacity: .5; cursor: default; }
    summary { cursor: pointer; }
    details label { display: grid; gap: 4px; margin-top: 8px; }
    .end { justify-self: end; }`;
  /** Null while Maven works it out. */
  @property({ attribute: false }) report: ChangesReport | null = null;
  @state() private left = new Set<string>();
  @state() private why = '';
  @state() private who = '';
  @state() private version = '';
  @state() private rollout: Rollout = {};
  protected language = new LanguageController(this);

  private get pending() { return this.report?.items.filter((i) => i.level !== 'SAFE' && !i.acceptedIn) ?? []; }
  private tell(name: string, detail: unknown = null) { this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true })); }
  private accept(e: Event) {
    e.preventDefault();
    const accepts = this.pending.filter((i) => !this.left.has(i.key)).map((i) => i.key);
    const title = this.why.trim().split(/[.\n]/)[0].slice(0, 60);
    const slug = title.normalize('NFD').replace(/[^A-Za-z0-9]+/g, '-').replace(/^-|-$/g, '').toLowerCase() || 'change';
    const plan: Rollout = {};
    for (const field of rolloutFields) {
      const value = this.rollout[field]?.trim();
      if (value) plan[field] = value;
    }
    this.tell('changes-accepted', { ...plan, name: `${slug}-${Date.now().toString(36)}`, title, why: this.why.trim(), approvedBy: this.who.split(',').map((x) => x.trim()).filter(Boolean), accepts } satisfies Acceptance);
    this.why = this.who = '';
    this.rollout = {};
  }
  private row(i: SystemChange) {
    const open = i.level !== 'SAFE' && !i.acceptedIn;
    return html`<div class="row">
      ${open ? html`<input type="checkbox" aria-label=${i.key} .checked=${!this.left.has(i.key)} @change=${() => { const left = new Set(this.left); if (!left.delete(i.key)) left.add(i.key); this.left = left; }} />` : html`<span>${i.level === 'SAFE' ? '·' : '✓'}</span>`}
      <div>${i.key}<div class="soft">${i.affects.length ? t('archi.changes.affects', { who: i.affects.join(', ') }) : t('archi.changes.affectsNobody')}${i.acceptedIn ? ` · ${t('archi.changes.acceptedIn', { file: i.acceptedIn })}` : ''}</div>
        ${i.missingRollout?.length ? html`<div class="NEEDS_DEFAULT">${t('archi.changes.incomplete', { fields: i.missingRollout.join(', ') })}</div>` : nothing}
      </div></div>`;
  }
  override render() {
    const r = this.report, chosen = this.pending.filter((i) => !this.left.has(i.key)).length;
    return html`<div class="box" role="dialog" aria-label=${t('archi.changes.title')}>
      <header><h3>${t('archi.changes.title')}</h3>${r?.baseline ? html`<span class="soft">${t('archi.changes.since', { version: r.baseline })}</span>` : nothing}
        <button @click=${() => this.tell('changes-closed')}>${t('archi.changes.close')}</button></header>
      <modux-itil></modux-itil>
      ${!r ? html`<p>${t('archi.changes.working')}</p>` : html`
        ${!r.baseline ? html`<p>${t('archi.changes.nothingReleased')}</p>` : !r.items.length ? html`<p>${t('archi.changes.none')}</p>` : nothing}
        ${LEVELS.map(([level, title]) => { const of = r.items.filter((i) => i.level === level); return of.length ? html`<h4 class=${level}>${t(title)}</h4>${of.map((i) => this.row(i))}` : nothing; })}
        ${this.pending.length ? html`<form @submit=${this.accept}>
          <label>${t('archi.changes.why')}</label><textarea rows="2" required .value=${this.why} @input=${(e: Event) => (this.why = (e.target as HTMLTextAreaElement).value)}></textarea>
          <label>${t('archi.changes.who')}</label><input required .value=${this.who} @input=${(e: Event) => (this.who = (e.target as HTMLInputElement).value)} />
          <details>
            <summary>${t('archi.changes.rollout')}</summary>
            ${rolloutFields.map((field) => html`<label>${t(`archi.changes.${field}`)}
              <textarea rows="2" .value=${this.rollout[field] ?? ''}
                @input=${(e: Event) => { this.rollout = { ...this.rollout, [field]: (e.target as HTMLTextAreaElement).value }; }}></textarea>
            </label>`)}
          </details>
          <button class="end" ?disabled=${!chosen || !this.why.trim() || !this.who.trim()}>${t('archi.changes.accept', { n: chosen })}</button></form>`
        : html`<form @submit=${(e: Event) => { e.preventDefault(); this.tell('changes-released', this.version.trim()); }}>
          <label>${t('archi.changes.version')}</label><input required pattern="[A-Za-z0-9][A-Za-z0-9._\\-]*" .value=${this.version} @input=${(e: Event) => (this.version = (e.target as HTMLInputElement).value)} />
          <button class="end" ?disabled=${!this.version.trim()}>${t('archi.changes.release')}</button></form>`}`}
    </div>`;
  }
}
