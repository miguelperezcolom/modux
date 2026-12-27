import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { t } from '../i18n/index.js';
import type { ModuxModel } from '../model.js';
import { impactOf, pathTo, type Impact } from './impact.js';

@customElement('modux-impact')
export class ImpactPanel extends LitElement {
  @property({ attribute: false }) model!: ModuxModel;
  @property() selected = '';
  @property({ attribute: false }) choose!: (id: string, scenarios?: boolean) => void;
  @property({ attribute: false }) kindLabel!: (kind: string) => string;
  @state() private expanded?: Impact;

  static styles = css`
    :host { display: block; overflow-wrap: anywhere; }
    summary { margin: 8px 0 4px; font-weight: bold; cursor: pointer; }
    button { font: inherit; color: inherit; background: none; border: 0; cursor: pointer; text-align: left;
      display: block; padding: 4px; border-radius: 4px; width: 100%; }
    button:hover, button[aria-expanded=true] { background: #e2e8f0; }
    span, p { color: #64748b; font-weight: normal; }
    ol { margin: 4px 0; padding-left: 24px; border-left: 2px solid #94a3b8; }
  `;

  private result?: ReturnType<typeof impactOf>;
  protected willUpdate(changed: Map<PropertyKey, unknown>) {
    if (changed.has('model') || changed.has('selected')) {
      this.result = impactOf(this.model, this.selected);
      this.expanded = undefined;
    }
  }

  private path(target: Impact) {
    return html`<ol>${pathTo(target).map(({ element, via }) => html`<li>
      <button title=${element.id} @click=${() => this.choose(element.id)}>
        ${via ? html`<span>${via.uncertain ? '? ' : ''}${t(`archi.analysis.${via.reason}`)} · </span>` : nothing}
        ${element.label}</button></li>`)}</ol>`;
  }

  protected render() {
    if (!this.result) return nothing;
    const { affected, checks } = this.result;
    return html`<p>${t('archi.analysis.explain')}</p>
      <details class="checks"><summary>${t('archi.analysis.checks')} <span>${checks.length}</span></summary>
        ${checks.map(({ useCase, scenario, via }) => html`<button title=${scenario.id} @click=${() => this.choose(useCase.id, true)}>
          <b>${scenario.name || scenario.text || scenario.id}</b> · ${useCase.label}
          <br><span>${via.possible ? '? ' : ''}${t('archi.analysis.via')} ${via.element.label}</span></button>`)}
      </details>
      ${[false, true].map(possible => {
        const rows = affected.filter(x => x.possible === possible);
        return html`<details class=${possible ? 'possible' : 'directed'}>
          <summary>${t(possible ? 'archi.analysis.possible' : 'archi.analysis.impact')} <span>${rows.length}</span></summary>
          ${rows.map(row => html`<button title=${row.element.id} aria-expanded=${this.expanded === row}
            @click=${() => this.expanded = this.expanded === row ? undefined : row}>
            <b>${row.element.label}</b> <span>${this.kindLabel(row.element.kind)} · ${t('archi.analysis.distance')} ${row.distance}</span>
          </button>${this.expanded === row ? this.path(row) : nothing}`)}
        </details>`;
      })}`;
  }
}
