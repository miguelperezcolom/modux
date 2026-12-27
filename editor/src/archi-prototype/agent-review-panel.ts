import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t } from '../i18n/index.js';
import type { ModelStore } from '../store/store.js';
import { agentReview, type AgentReview } from './agent-review.js';

type Surface = AgentReview | AgentReview['gateways'][number];

@customElement('modux-agent-review')
export class AgentReviewPanel extends LitElement {
  protected language = new LanguageController(this);
  @property({ attribute: false }) store!: ModelStore;
  @property({ attribute: false }) agents: { id: string; name: string }[] = [];
  @property({ attribute: false }) openElement!: (id: string) => void;
  @state() private selected = '';

  static override styles = css`
    :host { flex: none; }
    button, select { font: inherit; border: 1px solid #cbd5e1; border-radius: 6px; background: white; color: #334155; padding: 6px 12px; cursor: pointer; }
    button:hover { background: #eff6ff; }
    [data-agent-review] { margin: 0 8px 6px; width: calc(100% - 16px); }
    dialog { font: 14px/1.5 system-ui; color: #172033; border: 0; border-radius: 14px; padding: 0; width: min(1050px,92vw); box-shadow: 0 16px 70px #0f172a40; }
    dialog::backdrop { background: #0f172a66; }
    header, .line { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
    header { padding: 16px 20px; border-bottom: 1px solid #e2e8f0; }
    h2 { font-size: 19px; margin: 0 auto 0 0; }
    select { max-width: 46%; }
    main { overflow: auto; max-height: 65vh; overflow-wrap: anywhere; padding: 0 20px 20px; }
    article { border: 1px solid #cbd5e1; border-radius: 10px; padding: 12px 16px; margin-top: 12px; }
    .link { color: #1d4ed8; border: 0; padding: 0; text-align: left; font-weight: 600; }
    .heading { font-size: 16px; font-weight: 600; }
    .sub { margin: 10px 0 4px; font-weight: 600; }
    table { text-align: left; width: 100%; border-collapse: collapse; table-layout: fixed; margin: 10px 0; }
    th, td { padding: 8px; vertical-align: top; border-bottom: 1px solid #e2e8f0; }
    th { background: #f1f5f9; font-size: 13px; }
    td:first-child { width: 24%; }
    small, p { display: block; color: #475569; }
    p { margin: 10px 0; }
    small { margin: 4px 0; font-size: 12px; }
    code { font-size: 12px; }
    .flag { display: inline-block; font-size: 12px; background: #fef3c7; color: #854d0e; padding: 1px 5px; border-radius: 4px; }
    .risk { background: #ffe4e6; color: #9f1239; }
    .gateway { border-left: 3px solid #93c5fd; padding-left: 12px; margin-top: 16px; }
  `;

  private async open() {
    this.selected = this.agents[0]?.id ?? '';
    await this.updateComplete;
    this.renderRoot.querySelector('dialog')?.showModal();
  }

  private link(ref: { id: string; name: string; missing?: boolean }) {
    return ref.missing ? html`<span class="flag">${t('archi.agentReview.missing')} · ${ref.id}</span>`
      : html`<button class="link" data-review-id=${ref.id} title=${ref.id} @click=${() => {
        this.renderRoot.querySelector('dialog')?.close();
        this.openElement(ref.id);
      }}>${ref.name}</button>`;
  }

  private fields(fields: AgentReview['answer']) {
    return fields.length ? fields.map(field => html`<div>
      <span class="flag ${field.level === 'SENSITIVE' ? 'risk' : ''}">${field.level === 'unknown' ? t('archi.agentReview.unknown') : field.level}</span>
      <code>${field.path}</code></div>`) : '—';
  }

  private surface(item: Surface) {
    const other = [
      [t('archi.element.api'), item.apis], [t('archi.element.apiOperation'), item.operations],
      ['MCP', item.servers], [t('archi.layer.external'), item.external], [t('archi.element.queryService'), item.queries],
    ] as const;
    return html`
      ${item.tools.length ? html`<table>
        <thead><tr><th>${t('archi.element.useCase')}</th><th>${t('archi.agentReview.access')}</th>
          <th>${t('archi.useCase.input')}</th><th>${t('archi.useCase.result')}</th></tr></thead>
        <tbody>${item.tools.map(tool => html`<tr data-review-tool=${tool.id}>
          <td>${this.link(tool)}${tool.missing ? nothing : html`
            <small>${tool.kind === 'QUERY' ? tool.kind : html`<span class="flag">${tool.kind === 'COMMAND' ? tool.kind : t('archi.agentReview.unknown')}</span>`}</small>
            <small>REST ${tool.rest ? '✓' : '—'} · MCP ${tool.mcp ? '✓' : '—'}</small>`}</td>
          <td>${tool.missing ? nothing : html`
            ${tool.publicAccess ? html`<span class="flag risk">${t('archi.agentReview.public')}</span>` : nothing}
            ${tool.anonymous.length ? html`<div class="flag">${t('archi.agentReview.anonymous')} · ${tool.anonymous.join(', ')}</div>` : nothing}
            ${tool.approver ? html`<div>${t('archi.agentReview.approver')} · ${tool.approver.name}${tool.approver.missing ? ' ⚠' : ''}</div>` : nothing}
            ${tool.roles.length ? html`<div>${t('archi.agentReview.roles')} · ${tool.roles.join(', ')}</div>` : nothing}
            ${tool.permission ? html`<div>${t('archi.agentReview.permission')} · <code>${tool.permission}</code></div>` : nothing}
            ${tool.scopes.map(rule => html`<div><code>${rule}</code></div>`)}
            ${!tool.publicAccess && !tool.anonymous.length && !tool.roles.length && !tool.permission && !tool.scopes.length
              ? html`<span class="flag">${t('archi.agentReview.noRules')}</span>` : nothing}`}</td>
          <td>${this.fields(tool.input)}</td><td>${this.fields(tool.output)}</td>
        </tr>`)}</tbody></table>` : html`<small>${t('archi.agentReview.noTools')}</small>`}
      ${other.map(([label, ids]) => ids.length ? html`<small>${label} · ${ids.join(', ')}</small>` : nothing)}
      ${item.rags.map(rag => html`<div class="sub">RAG · ${this.link(rag)}</div>
        ${rag.reads.map(read => html`<div class="line">${t('archi.element.readModel')} · ${this.link(read)} ${this.fields(read.findings)}</div>`)}
        ${rag.content.length ? html`<small>${t('archi.agentReview.sources')} · ${rag.content.join(', ')}</small>` : nothing}
        ${([[t('archi.element.externalTable'), rag.tables], ['API', rag.apis], [t('archi.element.externalSystem'), rag.systems],
          [t('archi.agentReview.contexts'), rag.contexts]] as const).map(([label, ids]) =>
          ids.length ? html`<small>${label} · ${ids.join(', ')}</small>` : nothing)}`)}
    `;
  }

  private section(agent: AgentReview) {
    return html`<article data-review-agent=${agent.id}>
      <div class="line heading">${this.link(agent)} <small>${agent.externalAgent ? t('archi.layer.external') : t('archi.agentReview.internal')}</small></div>
      ${agent.answer.length ? html`<div class="line">${t('archi.agentReview.answer')} ${this.fields(agent.answer)}</div>` : nothing}
      ${agent.workflows.map(workflow => html`<div class="line">${t('archi.element.workflow')} · ${this.link(workflow)} → ${workflow.step}</div>`)}
      ${agent.delegates.length ? html`<div class="line">${t('archi.agentReview.delegates')} ${agent.delegates.map(d => this.link(d))}</div>` : nothing}
      ${this.surface(agent)}
      ${agent.gateways.map(gateway => html`<div class="gateway">
        ${t('archi.element.mcpGateway')} · ${this.link(gateway)}
        ${gateway.missing ? nothing : this.surface(gateway)}</div>`)}
    </article>`;
  }

  override render() {
    return html`<button data-agent-review @click=${() => this.open()}>${t('archi.agentReview.title')}</button>
      <dialog aria-labelledby="review-title" @keydown=${(e: KeyboardEvent) => e.stopPropagation()} @close=${() => { this.selected = ''; }}>
        <header><h2 id="review-title">${t('archi.agentReview.title')}</h2>
          <select aria-label=${t('archi.element.aiAgent')} @change=${(e: Event) => { this.selected = (e.target as HTMLSelectElement).value; }}>
            ${this.agents.map(agent => html`<option value=${agent.id} ?selected=${agent.id === this.selected}>${agent.name}</option>`)}
          </select>
          <form method="dialog"><button>${t('archi.changes.close')}</button></form>
        </header>
        <main><p>${t('archi.agentReview.help')}</p>
          ${this.selected ? agentReview(this.store, this.selected).map(agent => this.section(agent)) : nothing}
        </main>
      </dialog>`;
  }
}
