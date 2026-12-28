import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t, type MessageKey } from '../i18n/index.js';
import type { ModelStore } from '../store/store.js';
import { deliveryTrace } from './delivery-trace.js';
import { hostBridge, type Bridge } from '../host/ide-fs.js';
import { deploymentMatrix, status, type Target } from './deployments.js';

const tracePath = 'changes/delivery-trace.json';
const pageSize = 20;
const path = 'changes/deployments.json';

@customElement('modux-deployments')
export class DeploymentPanel extends LitElement {
  protected language = new LanguageController(this);
  @property({ attribute: false }) store: ModelStore | null = null;
  @property({ attribute: false }) services: { id: string; name: string }[] = [];
  @state() private matrix?: ReturnType<typeof deploymentMatrix>;
  @state() private message: MessageKey = 'archi.deployments.loading';
  private request = 0;
  @state() private trace?: ReturnType<typeof deliveryTrace> | null;
  @state() private tracing = false;
  @state() private query = '';
  @state() private start = 0;
  private refresh?: number;

  static override styles = css`
    :host { flex: none; }
    button { font: inherit; border: 1px solid #cbd5e1; border-radius: 6px; background: white; color: #334155; padding: 6px 12px; cursor: pointer; }
    button:hover { background: #eff6ff; }
    [data-deployments] { margin: 0 8px 6px; width: calc(100% - 16px); }
    dialog { font: 14px/1.5 system-ui; color: #172033; border: 0; border-radius: 14px; padding: 0; width: min(1050px,92vw); box-shadow: 0 16px 70px #0f172a40; }
    dialog::backdrop { background: #0f172a66; }
    header { display: flex; align-items: center; justify-content: space-between; padding: 20px 24px; }
    h2 { font-size: 21px; margin: 0 0 4px; }
    section { overflow: auto; max-height: 65vh; }
    table { width: 100%; border-spacing: 0; text-align: left; }
    th, td { min-width: 180px; max-width: 340px; overflow-wrap: anywhere; border-top: 1px solid #e2e8f0; padding: 16px 24px; vertical-align: top; }
    th { background: #f8fafc; position: sticky; left: 0; min-width: 130px; }
    thead th { top: 0; z-index: 1; background: #eef2f8; padding-block: 10px; }
    thead th:first-child { z-index: 2; }
    small, code { font-size: 12px; color: #526179; font-weight: normal; }
    small { display: block; margin-top: 4px; }
    strong { display: inline-block; font-size: 11px; letter-spacing: .05em; padding: 2px 9px; border-radius: 12px; color: #475569; background: #f1f5f9; margin-bottom: 6px; }
    [data-status=MATCH] { background: #dcfce7; color: #166534; }
    [data-status=MIXED] { background: #fef3c7; color: #92400e; }
    [data-status=DRIFT] { background: #ffe4e6; color: #9f1239; }
    [data-status=RUNNING] { background: #dbeafe; color: #1e40af; }
    [data-status=STOPPED] { background: #e2e8f0; color: #1e293b; }
    nav { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; padding: 0 24px 12px; }
    input { font: inherit; border: 1px solid #94a3b8; padding: 6px; border-radius: 6px; flex: 1; }
    nav small { width: 100%; }
    button:disabled { opacity: .5; cursor: default; }
    [data-trace] { table-layout: fixed; }
    [data-trace] th { position: sticky; left: auto; }
    [data-trace] th, [data-trace] td { min-width: 0; padding: 10px 14px; }
    [data-status=OBSERVED] { background: #dbeafe; color: #1e40af; }
    [data-status=AMBIGUOUS], [data-status=STALE], .warning { color: #92400e; background: #fef3c7; }
    p { margin: 0; padding: 16px 24px; background: #f8fafc; }
  `;

  private async open() {
    const bridge = hostBridge();
    if (!bridge) return;
    const request = ++this.request;
    this.matrix = undefined;
    this.trace = undefined;
    this.tracing = false;
    this.query = '';
    this.start = 0;
    this.message = 'archi.deployments.loading';
    this.renderRoot.querySelector('dialog')!.showModal();
    try {
      const exists = await bridge({ op: 'exists', path });
      const json = exists ? await bridge({ op: 'read', path }) : null;
      if (request !== this.request) return;
      if (!exists) { this.message = 'archi.deployments.missing'; return; }
      if (typeof json !== 'string') throw new Error('Invalid snapshot');
      const deployments = this.store?.all('deployments') ?? [];
      const configs = deployments.length ? deployments : this.store?.all('projects') ?? [];
      const environments = configs.flatMap(config =>
        Array.isArray(config.environments) ? config.environments.map(e => e.environment) : []);
      const matrix = deploymentMatrix(this.services.map(s => s.id), json, environments);
      if (matrix.environments.length && matrix.rows.size) {
        this.matrix = matrix;
        void this.readTrace(bridge, request, matrix);
      }
      else this.message = 'archi.deployments.empty';
    } catch {
      if (request === this.request) this.message = 'archi.deployments.invalid';
    }
  }

  private async readTrace(bridge: Bridge, request: number, matrix: ReturnType<typeof deploymentMatrix>) {
    try {
      if (!await bridge({ op: 'exists', path: tracePath }) || request !== this.request) return;
      const data = await bridge({ op: 'read', path: tracePath });
      if (request !== this.request) return;
      if (typeof data !== 'string') throw Error('Invalid delivery trace');
      this.trace = deliveryTrace(data, matrix);
    } catch {
      if (request === this.request) this.trace = null;
    }
  }

  private clearTrace() {
    this.request++;
    this.tracing = false;
    window.clearTimeout(this.refresh);
  }

  override disconnectedCallback() {
    this.clearTrace();
    super.disconnectedCallback();
  }

  private moveTo(start: number) {
    this.start = start;
    this.renderRoot.querySelector('section')?.scrollTo(0, 0);
  }

  private renderTrace(trace: ReturnType<typeof deliveryTrace>) {
    const term = this.query.trim().toLowerCase();
    const matches = term ? trace.rows.filter(({ entry: e, change: c }) =>
      [c.record, c.key, e.serviceId, e.environment, e.release, e.version, e.revision]
        .some(value => value.toLowerCase().includes(term))) : trace.rows;
    const page = matches.slice(this.start, this.start + pageSize);
    const now = Date.now();
    // Refresh on the first visible expiry even if the user leaves this page open.
    const expiry = Math.min(...page.map(row => row.expires).filter(date => date >= now));
    window.clearTimeout(this.refresh);
    if (Number.isFinite(expiry)) {
      this.refresh = window.setTimeout(() => this.requestUpdate(), Math.min(expiry - now + 1, 2147483647));
    }
    return html`<nav>
      <input type="search" aria-label=${t('archi.trace.search')} placeholder=${t('archi.trace.search')}
        .value=${this.query} @input=${(event: Event) => {
          this.query = (event.target as HTMLInputElement).value;
          this.moveTo(0);
        }} />
      <span role="status">${page.length ? this.start + 1 : 0}–${this.start + page.length} / ${matches.length}</span>
      <button ?disabled=${!this.start} @click=${() => this.moveTo(this.start - pageSize)}>${t('archi.life.previous')}</button>
      <button ?disabled=${this.start + pageSize >= matches.length} @click=${() => this.moveTo(this.start + pageSize)}>${t('archi.life.next')}</button>
      <small>${t('archi.trace.note')} · ${trace.generatedAt}</small>
    </nav>
    <section><table data-trace>
      <thead><tr>${(['change', 'approval', 'release', 'deployment'] as const).map(key =>
        html`<th scope="col">${t(`archi.trace.${key}`)}</th>`)}</tr></thead>
      <tbody>${page.map(({ entry: e, change: c, status, expires, beforeReview }) => {
        const label = now > expires ? 'STALE' : status;
        return html`<tr>
          <th scope="row">${c.record}<small>${c.key}</small></th>
          <td>${c.approvedBy.join(', ')}
            <small>${t(c.rolloutComplete ? 'archi.trace.complete' : 'archi.trace.incomplete')}</small>
            ${e.review ? html`<details><summary>${e.review.repository} #${e.review.pullRequest}</summary>
              <small>${t('archi.trace.review')}</small>
              ${e.review.reviews.map(v => html`<small>${v.login} · #${v.reviewId} · ${v.submittedAt}</small>`)}
            </details>` : nothing}</td>
          <td>${e.release} · ${e.version}<small><code>${e.revision}</code></small></td>
          <td><strong data-status=${label}>${label}</strong>
            <div>${e.serviceId} · ${e.environment}</div><small>${e.versions?.join(', ')}</small>
            <small>${e.observedAt} ${e.source}</small>
            ${beforeReview ? html`<small class="warning">${t('archi.trace.before')}</small>` : nothing}</td>
        </tr>`;
      })}</tbody>
    </table></section>`;
  }

  private cell(target: Target = {}) {
    const label = status(target);
    return html`<td>
      <strong data-status=${label}>${label}</strong>
      <div>${t('archi.deployments.desired')} · ${target.desired ?? '—'}</div>
      <div>${t('archi.deployments.observed')} · ${target.versions?.join(', ') || '—'}</div>
      <small>${target.observedAt} ${target.source ? html`<div>${target.source}</div>` : nothing}</small>
    </td>`;
  }

  override render() {
    if (!hostBridge()) return nothing;
    const matrix = this.matrix;
    return html`<button data-deployments @click=${this.open}>${t('archi.deployments.title')}</button>
      <dialog aria-labelledby="deployment-title" @close=${this.clearTrace} @keydown=${(e: KeyboardEvent) => e.stopPropagation()}>
        <header><div><h2 id="deployment-title">${t('archi.deployments.title')}</h2>
          ${t('archi.deployments.snapshot')} · <code>.modux/${path}</code></div>
          <form method="dialog"><button>${t('archi.changes.close')}</button></form>
        </header>
        ${this.trace === null ? html`<p role="status">${t('archi.trace.invalid')} <code>${tracePath}</code></p>` : nothing}
        ${this.trace ? html`<nav><button @click=${() => {
          window.clearTimeout(this.refresh);
          this.tracing = !this.tracing;
        }}>${t(this.tracing ? 'archi.trace.back' : 'archi.trace.open')}</button></nav>` : nothing}
        ${this.tracing && this.trace ? this.renderTrace(this.trace) : matrix ? html`<section><table>
          <thead><tr><th scope="col">${t('archi.deployments.service')}</th>
            ${matrix.environments.map(env => html`<th scope="col">${env}</th>`)}</tr></thead>
          <tbody>${this.services.map(s => html`<tr><th scope="row">${s.name}<small>${s.id}</small></th>
            ${matrix.environments.map(env => this.cell(matrix.rows.get(s.id)?.get(env)))}</tr>`)}</tbody>
        </table></section>` : html`<p role="status">${t(this.message)}</p>`}
      </dialog>`;
  }
}
