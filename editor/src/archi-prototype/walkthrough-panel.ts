import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t } from '../i18n/index.js';
import type { walkthrough } from './walkthrough.js';

@customElement('modux-walkthrough')
export class WalkthroughPanel extends LitElement {
  @property({ attribute: false }) story!: ReturnType<typeof walkthrough>;
  @property({ attribute: false }) openElement!: (id: string) => void;
  @state() private current?: { flow: string; index: number };

  constructor() {
    super();
    new LanguageController(this);
  }

  static styles = css`
    :host { grid-column: 1/-1; min-width: 0; padding: 12px; background: #f2f7ff; border: 1px solid #c9def8;
      border-radius: 8px; color: #172f53; line-height: 1.5; overflow-wrap: anywhere; }
    header, nav { display:flex; align-items:center; gap:8px; flex-wrap:wrap; justify-content:space-between; }
    p { margin: 6px 0; }
    select, button { font:inherit; border:1px solid #adc5e0; color:#194c92; background:white;
      border-radius:5px; padding:5px 8px; max-width:100%; cursor:pointer; }
    select { width:100%; margin-top:8px; }
    button:disabled { opacity:.5; cursor:default; }
    nav { margin-top:10px; }
    .links { display:flex; gap:6px; flex-wrap:wrap; }
    .gap { color:#874300; background:#fff3dc; padding:6px; }
  `;

  render() {
    const { flow, cards } = this.story;
    const index = this.current?.flow === flow.id && this.current.index < cards.length ? this.current.index : 0;
    const go = (i: number) => { this.current = { flow: flow.id, index: i }; };
    const card = cards[index];
    const last = index === cards.length - 1;
    return html`
      <header><strong>${t('archi.walk.title')}</strong>
        ${card ? t('archi.walk.progress', { n: index + 1, total: cards.length }) : nothing}</header>
      ${flow.triggerEvent ? html`<p>${t('archi.walk.start', { name: flow.triggerEvent })}</p>` : nothing}
      ${card ? html`
        <select aria-label=${t('archi.walk.jump')} @change=${(e: Event) => go((e.target as HTMLSelectElement).selectedIndex)}>
          ${cards.map(({ step, gaps }, i) => html`<option .selected=${i === index}>${i + 1}. ${step.name || step.id} ${gaps.length ? '⚠' : ''}</option>`)}
        </select>
        <section aria-live="polite" aria-atomic="true">
          <p><b>${card.step.name || card.step.id}</b>${card.step.type ? ' · ' + card.step.type : ''}</p>
          <p>${card.text.join(' ')}</p>
          ${card.gaps.map(gap => html`<p class="gap">${gap}</p>`)}
          ${last && flow.onCompletionEventName ? html`<p>${t('archi.walk.finish', { name: flow.onCompletionEventName })}</p>` : nothing}
        </section>
        <div class="links">${card.links.map(link => html`
          <button title=${link.id} @click=${() => this.openElement(link.id)}>${link.label} ↗</button>`)}</div>
        <nav>
          <button ?disabled=${!index} @click=${() => go(index - 1)}>${t('archi.walk.previous')}</button>
          <button ?disabled=${last} @click=${() => go(index + 1)}>${t('archi.walk.next')}</button>
        </nav>` : html`<p>${t('archi.walk.empty')}</p>`}
      ${!card || card.gaps.length ? html`<button @click=${() => this.openElement(flow.id)}>${t('archi.walk.edit')}</button>` : nothing}
    `;
  }
}
