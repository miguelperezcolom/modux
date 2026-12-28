import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t } from '../i18n/index.js';
import type { ViewDocument } from '../host/ide-fs.js';
import type { ModuxModel } from '../model.js';
import { lifecycle, milestones, type Scope } from './lifecycle.js';

const pageSize = 20;

/** A read-only review in the Main inspector. Open a finding to edit the original element. */
@customElement('modux-lifecycle')
export class LifecyclePanel extends LitElement {
  @property({ attribute: false }) model!: ModuxModel;
  @property() selected = '';
  @property() scope!: Scope;
  @property({ attribute: false }) choose!: (id: string) => void;
  @property({ attribute: false }) views?: ViewDocument[] | null;
  @property({ attribute: false }) openView?: (path: string) => void;
  @state() private expanded = false;
  @state() private query = '';
  @state() private gapsOnly = false;
  @state() private offset = 0;
  protected language = new LanguageController(this);
  private review?: ReturnType<typeof lifecycle>;

  static styles = css`
    :host { grid-column:1/-1; display:block; min-width:0; overflow-wrap:anywhere; color:#334155; }
    button, input { font:inherit; border:1px solid #cbd5e1; border-radius:5px; background:white;
      padding:4px 7px; color:inherit; max-width:100%; min-width:0; }
    button { cursor:pointer; text-align:left; color:#1e40af; }
    button:hover { background:#e0eafe; } button:disabled { color:#64748b; cursor:default; }
    .toggle { width:100%; font-weight:600; background:#eef4ff; padding:7px; }
    .line, article { display:flex; flex-wrap:wrap; gap:5px; align-items:center; margin:6px 0; }
    section, article { border-top:1px solid #cbd5e1; padding:6px 0; }
    span, p { color:#475569; font-size:12px; margin:4px 0; }
    .gap { border-left:3px solid #b45309; background:#fff7ed; color:#92400e; padding:3px 6px; }
    .row { width:100%; } input[type=search] { flex:1 1 160px; }
    summary { cursor:pointer; color:#1e40af; } details { margin:6px 0; }
  `;

  protected willUpdate(changed: Map<PropertyKey, unknown>) {
    if (changed.has('selected') || changed.has('scope')) {
      this.query = '';
      this.gapsOnly = false;
      this.offset = 0;
    }
    if (!this.expanded) this.review = undefined;
    else if (!this.review || ['model', 'selected', 'scope', 'views'].some(key => changed.has(key))) {
      this.review = lifecycle(this.model, this.scope, this.selected, this.views);
    }
  }

  private link(id: string, label?: string) {
    if (!label) return html`<span class="gap">${t('archi.life.unknown')} · ${id}</span>`;
    if (id === this.selected) return html`<b>${label}</b>`;
    return html`<button title=${id} @click=${() => {
      this.closest('.body')?.scrollTo(0, 0);
      this.choose(id);
    }}>${label}</button>`;
  }

  private viewLink(view: ViewDocument) {
    return html`<button title=${view.file} ?disabled=${!this.openView} @click=${() => this.openView?.(view.path)}>${view.name}</button>`;
  }

  private checklist(data: ReturnType<typeof lifecycle>) {
    const { source, designs, decisions, rows, listedViews } = data;
    const gaps = rows.filter(r => r.gaps.length);
    const query = this.query.trim().toLowerCase();
    const found = (this.gapsOnly ? gaps : rows).filter(row => !query ||
      [row.title, row.id, ...row.links.map(l => l.name), ...row.scenarios.map(s => s.name)]
        .some(value => value?.toLowerCase().includes(query)));
    const from = Math.min(this.offset, Math.floor(Math.max(0, found.length - 1) / pageSize) * pageSize);
    return html`
      <p>${t('archi.life.hint')}</p>
      <div class="line"><b>${t('archi.life.source')}</b>
        ${source.length ? source.map(({ id, analysis }) => html`
          ${this.link(id, analysis?.name)}
          ${analysis ? html`<span>${t('archi.af.source')} · ${analysis.source?.trim() || t('archi.life.empty')}</span>` : nothing}`)
          : html`<span class="gap">${t('archi.life.noAnalysis')}</span>`}</div>
      ${designs.length ? designs.map(h => html`<section>
        <div class="line"><b>HLA</b> ${this.link(h.id, h.name)} <span>${h.revision}</span></div>
        <div class="line"><b>${t('archi.hla.decisions')}</b>
          ${h.decisionIds.length ? h.decisionIds.map(id => this.link(id, decisions.get(id)))
            : html`<span class="gap">${t('archi.life.noDecision')}</span>`}</div>
        <details><summary>${t('archi.life.followUp')} · ${milestones.filter(f => h[f]?.trim()).length}/${milestones.length}</summary>
          ${milestones.map(f => html`<p><b>${t(`archi.hla.${f}`)}</b> · ${h[f]?.trim() ||
            html`<span class="gap">${t('archi.life.empty')}</span>`}</p>`)}
        </details>
      </section>`) : html`<p class="gap">${t('archi.life.noDesign')}</p>`}
      ${this.scope === 'design' ? html`<div class="line"><b>${t('archi.hla.views')}</b>
        ${!listedViews.length ? html`<span class="gap">${t('archi.life.noViews')}</span>`
          : !this.views ? html`<span>${t('archi.life.unavailable')}</span>`
          : listedViews.map(({ view, file }) => view
            ? this.viewLink(view)
            : html`<span class="gap">${t('archi.hla.gone')} ${file}</span>`)}
      </div>` : nothing}
      <section>
        <b>${t('archi.life.count', { total: rows.length, n: gaps.length })}</b>
        ${!rows.length ? html`<p class="gap">${t('archi.life.noRequirements')}</p>` : nothing}
        ${rows.length > 1 || this.query || this.gapsOnly ? html`<div class="line">
          <input type="search" aria-label=${t('archi.life.filter')} placeholder=${t('archi.life.filter')} .value=${this.query}
            @keydown=${(e: KeyboardEvent) => e.stopPropagation()}
            @input=${(e: Event) => { this.offset = 0; this.query = (e.target as HTMLInputElement).value; }} />
          <label><input type="checkbox" .checked=${this.gapsOnly}
            @change=${() => { this.offset = 0; this.gapsOnly = !this.gapsOnly; }} />${t('archi.life.gapsOnly')}</label>
        </div>` : nothing}
        ${rows.length && !found.length ? html`<p>${t('archi.life.noMatches')}</p>` : nothing}
        ${found.length > pageSize ? html`<div class="line">
          <button ?disabled=${from === 0} @click=${() => this.offset = from - pageSize}>${t('archi.life.previous')}</button>
          <span>${from + 1}–${Math.min(from + pageSize, found.length)} / ${found.length}</span>
          <button ?disabled=${from + pageSize >= found.length} @click=${() => this.offset = from + pageSize}>${t('archi.life.next')}</button>
        </div>` : nothing}
        ${found.slice(from, from + pageSize).map(row => html`<article>
          <div class="row">${this.link(row.id, row.r && row.title)}</div>
          ${this.scope === 'design' && source.length > 1 ? html`<div class="line row">
            ${t('archi.life.source')} ${row.parents.map(a => this.link(a.id, a.name))}
          </div>` : nothing}
          ${row.r?.criterion ? html`<span class="row">${t('archi.req.criterion')} · ${row.r.criterion}</span>` : nothing}
          ${row.links.length ? html`<div class="line row"><span>${t('archi.req.resolvedBy')}</span>
            ${row.links.map(l => this.link(l.id, l.name))}
          </div>` : nothing}
          ${row.showing.length ? html`<div class="line row"><span>${t('archi.life.showing')}</span>
            ${row.showing.map(view => this.viewLink(view))}
          </div>` : nothing}
          ${row.scenarios.map(s => this.link(s.useCaseId, s.name))}
          ${row.r?.evidence ? html`<span class="row">${t('archi.req.evidence')} · ${row.r.evidence}</span>` : nothing}
          ${row.gaps.filter(g => g !== 'unknown').map(g => html`<span class="gap">${t(`archi.life.${g}`)}</span>`)}
        </article>`)}
      </section>`;
  }

  protected render() {
    return html`<button class="toggle" aria-expanded=${this.expanded}
        @click=${() => this.expanded = !this.expanded}>${this.expanded ? '▾' : '▸'} ${t('archi.life.title')}</button>
      ${this.review ? this.checklist(this.review) : nothing}`;
  }
}
