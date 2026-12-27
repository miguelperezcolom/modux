import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t } from '../i18n/index.js';
import type { WorkflowRef } from '../model.js';
import type { ModelStore } from '../store/store.js';
import { compareTrace, eventCoverage, traceBytes } from './workflow-trace.js';

@customElement('modux-workflow-trace')
export class WorkflowTracePanel extends LitElement {
  @property({ attribute: false }) flow!: WorkflowRef;
  @property({ attribute: false }) store!: ModelStore;
  @state() private expanded = false;
  @state() private report?: ReturnType<typeof compareTrace>;
  private revision = 0;

  constructor() {
    super();
    new LanguageController(this);
  }

  static styles = css`
    :host { grid-column:1/-1; min-width:0; overflow-wrap:anywhere; line-height:1.55; }
    summary, button { cursor:pointer; font:inherit; }
    summary { font-weight:bold; }
    p { margin:5px 0; }
    button { padding:4px 8px; margin-right:6px; }
    .warning { color:#874300; background:#fff3dc; padding:4px; }
    ol { padding-left:22px; }
  `;

  private clear() {
    this.revision++;
    this.report = undefined;
  }

  protected willUpdate(changed: Map<PropertyKey, unknown>) {
    if (changed.has('flow')) this.clear();
  }

  private async read(input: HTMLInputElement) {
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.clear();
    const revision = this.revision;
    if (file.size > traceBytes) { this.report = 'size'; return; }
    try {
      const text = await file.text();
      if (revision === this.revision && this.isConnected) this.report = compareTrace(this.flow, text);
    } catch {
      if (revision === this.revision) this.report = 'format';
    }
  }

  render() {
    const report = this.report;
    return html`<details @toggle=${(e: Event) => {
      this.expanded = (e.target as HTMLDetailsElement).open;
      if (!this.expanded) this.clear();
    }}>
      <summary>${t('archi.trace.title')}</summary>
      ${this.expanded ? html`
        <p>${t('archi.trace.help')}</p>
        <code>${JSON.stringify({ synthetic: true, workflowId: this.flow.id, events: [
          { stepId: this.flow.steps.find(s => !s.dependsOnStepIds?.length)?.id ?? 'step', status: 'WAITING' },
        ] })}</code>
        <p><input hidden type="file" accept=".json,application/json"
          @change=${(e: Event) => this.read(e.target as HTMLInputElement)} />
          <button @click=${() => this.renderRoot.querySelector('input')?.click()}>${t('archi.trace.import')}</button>
          ${report ? html`<button @click=${this.clear}>${t('archi.trace.clear')}</button>` : nothing}</p>
        <div aria-live="polite">
          ${typeof report === 'string' ? html`<p class="warning">${t(`archi.trace.${report}`)}</p>` : report ? html`
            <strong>${t('archi.trace.issues', { n: report.issues.length })}</strong>
            ${report.issues.map(i => html`<p class="warning">#${i.row} ${i.step} · ${t(`archi.trace.${i.issue}`)}</p>`)}
            <ol>${this.flow.steps.map(step => html`<li>${step.name} (<code>${step.id}</code>)
              ${step.completionEventName ? html`→ ${step.completionEventName}` : nothing}
              · <b>${report.states.get(step.id) ?? t('archi.trace.unseen')}</b></li>`)}</ol>
          ` : nothing}
        </div>
        <strong>${t('archi.trace.coverage')}</strong>
        ${eventCoverage(this.flow, this.store).map(item => html`<p>${item.name} ·
          ${item.issue ? t(`archi.trace.${item.issue}`) : item.version ?? t('archi.trace.version')}
          ${item.unhandled ? t('archi.trace.unhandled') : nothing}</p>`)}
      ` : nothing}
    </details>`;
  }
}
