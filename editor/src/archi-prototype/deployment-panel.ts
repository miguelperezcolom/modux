import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t, type MessageKey } from '../i18n/index.js';
import type { ModelStore } from '../store/store.js';
import { hostBridge } from '../host/ide-fs.js';
import { deploymentMatrix, status, type Target } from './deployments.js';

const path = 'changes/deployments.json';

@customElement('modux-deployments')
export class DeploymentPanel extends LitElement {
  protected language = new LanguageController(this);
  @property({ attribute: false }) store: ModelStore | null = null;
  @property({ attribute: false }) services: { id: string; name: string }[] = [];
  @state() private matrix?: ReturnType<typeof deploymentMatrix>;
  @state() private message: MessageKey = 'archi.deployments.loading';
  private request = 0;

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
    p { margin: 0; padding: 16px 24px; background: #f8fafc; }
  `;

  private async open() {
    const bridge = hostBridge();
    if (!bridge) return;
    const request = ++this.request;
    this.matrix = undefined;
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
      if (matrix.environments.length && matrix.rows.size) this.matrix = matrix;
      else this.message = 'archi.deployments.empty';
    } catch {
      if (request === this.request) this.message = 'archi.deployments.invalid';
    }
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
      <dialog aria-labelledby="deployment-title" @keydown=${(e: KeyboardEvent) => e.stopPropagation()}>
        <header><div><h2 id="deployment-title">${t('archi.deployments.title')}</h2>
          ${t('archi.deployments.snapshot')} · <code>.modux/${path}</code></div>
          <form method="dialog"><button>${t('archi.changes.close')}</button></form>
        </header>
        ${matrix ? html`<section><table>
          <thead><tr><th scope="col">${t('archi.deployments.service')}</th>
            ${matrix.environments.map(env => html`<th scope="col">${env}</th>`)}</tr></thead>
          <tbody>${this.services.map(s => html`<tr><th scope="row">${s.name}<small>${s.id}</small></th>
            ${matrix.environments.map(env => this.cell(matrix.rows.get(s.id)?.get(env)))}</tr>`)}</tbody>
        </table></section>` : html`<p role="status">${t(this.message)}</p>`}
      </dialog>`;
  }
}
