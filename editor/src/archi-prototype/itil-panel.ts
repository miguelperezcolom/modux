import { LitElement, css, html, nothing } from 'lit';
import { customElement, state } from 'lit/decorators.js';
import { LanguageController, t } from '../i18n/index.js';
import { hostBridge } from '../host/ide-fs.js';
import { itilControls, linkControls } from './itil.js';

const profile = 'changes/itil.json';
const trace = 'changes/delivery-trace.json';
const size = 10;
type Rows = ReturnType<typeof linkControls>;

/** A separate reader so neither loading nor filtering evidence touches the acceptance form. */
@customElement('modux-itil')
export class ItilPanel extends LitElement {
  protected language = new LanguageController(this);
  @state() private available = false;
  @state() private open = false;
  @state() private rows?: Rows | null;
  @state() private traceError = false;
  @state() private query = '';
  @state() private start = 0;
  private request = 0;
  private timer?: number;

  static override styles = css`
    button, input { font: inherit; padding: 5px 8px; border: 1px solid #94a3b8; border-radius: 4px; background: white; }
    button { cursor: pointer; } button:disabled { opacity: .5; cursor: default; }
    button[aria-expanded] { margin-top: 12px; }
    nav { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; margin-bottom: 8px; }
    input { flex: 1; min-width: 180px; }
    section { overflow: auto; max-height: 43vh; }
    article { overflow-wrap: anywhere; border-top: 1px solid #cbd5e1; padding: 10px 6px; line-height: 1.6; }
    dl { display: grid; grid-template-columns: minmax(100px, 30%) 1fr; gap: 3px 8px; margin: 6px 0 0; }
    dt { color: #475569; }
    dd { margin: 0; }
    .warning { color: #92400e; background: #fef3c7; }
  `;

  override connectedCallback() {
    super.connectedCallback();
    const bridge = hostBridge();
    const request = ++this.request;
    if (bridge) void bridge({ op: 'exists', path: profile }).then(found => {
      if (request === this.request) this.available = !!found;
    }).catch(() => { /* An optional extension must not block acceptance. */ });
  }

  override disconnectedCallback() {
    ++this.request;
    window.clearTimeout(this.timer);
    super.disconnectedCallback();
  }

  private async toggle() {
    const request = ++this.request;
    window.clearTimeout(this.timer);
    this.open = !this.open;
    if (!this.open) return;
    this.rows = undefined;
    this.traceError = false;
    this.query = '';
    this.start = 0;
    try {
      const bridge = hostBridge()!;
      const json = await bridge({ op: 'read', path: profile });
      if (request !== this.request) return;
      if (typeof json !== 'string') throw Error('Missing profile');
      const controls = itilControls(json);
      try {
        const exists = await bridge({ op: 'exists', path: trace });
        const data = exists ? await bridge({ op: 'read', path: trace }) : undefined;
        if (request !== this.request) return;
        if (exists && typeof data !== 'string') throw Error('Missing report');
        this.rows = linkControls(controls, typeof data === 'string' ? data : undefined);
      } catch {
        if (request !== this.request) return;
        this.traceError = true;
        this.rows = linkControls(controls);
      }
    } catch {
      if (request === this.request) this.rows = null;
    }
  }

  private moveTo(start: number) {
    this.start = start;
    this.renderRoot.querySelector('section')?.scrollTo(0, 0);
  }

  private row({ control: c, evidence, before }: Rows[number], now: number) {
    const a = c.authorization;
    const d = evidence?.delivery;
    return html`<article>
      <strong>${c.changeId} · ${c.record}</strong> · ${c.type} · ${t('archi.changes.itil.risk')} ${c.risk}
      <div>${c.serviceId} · ${c.environment} · ${c.release} · ${c.version}</div>
      <code>${c.revision}</code>
      <dl>
        <dt>${t('archi.changes.itil.auth')}</dt>
        <dd>${a ? html`${a.decision} · ${a.by} · ${a.at} · ${a.reference}
          ${Date.parse(a.at) > now ? html`<div class="warning">${t('archi.changes.itil.future')}</div>` : nothing}`
          : t('archi.changes.itil.pending')}</dd>
        <dt>${t('archi.changes.itil.activation')}</dt><dd>${c.activation}</dd>
        ${c.rollbackTo ? html`<dt>${t('archi.changes.itil.rollback')}</dt><dd>${c.rollbackTo}</dd>` : nothing}
        <dt>${t('archi.changes.itil.incidents')}</dt><dd>${c.incidents.join(', ') || '—'}</dd>
        <dt>${t('archi.changes.itil.review')}</dt><dd>${c.review ?? '—'}</dd>
        ${d && evidence ? html`
          <dt>${t('archi.changes.itil.approvals')}</dt><dd>${[...evidence.approvers].join(', ')}</dd>
          ${d.review ? html`<dt>${t('archi.changes.itil.reviews')}</dt>
            <dd>${d.review.repository} #${d.review.pullRequest} · ${d.review.reviews.map(r => r.login + ' #' + r.reviewId).join(', ')}</dd>` : nothing}
          <dt>${t('archi.changes.itil.deployment')} ${evidence.generatedAt}</dt>
          <dd>${d.status} · ${d.versions?.join(', ') || '—'} <div>${d.observedAt} ${d.source}</div>
            ${now > evidence.expires || d.status === 'STALE' ? html`<div class="warning">${t('archi.changes.itil.stale')}</div>` : nothing}
            ${before ? html`<div class="warning">${t('archi.changes.itil.before')}</div>` : nothing}
          </dd>` : nothing}
      </dl>
      ${evidence ? html`<small>${evidence.keys.join(' · ')}</small>` : html`<div class="warning">${t('archi.changes.itil.missing')}</div>`}
    </article>`;
  }

  private list(rows: Rows) {
    const term = this.query.toLowerCase().trim();
    const matches = term ? rows.filter(r => r.search.includes(term)) : rows;
    const page = matches.slice(this.start, this.start + size);
    const now = Date.now();
    const expiry = Math.min(...page.map(r => r.evidence?.expires ?? Infinity).filter(n => n >= now));
    window.clearTimeout(this.timer);
    if (Number.isFinite(expiry)) this.timer = window.setTimeout(() => this.requestUpdate(), Math.min(expiry - now + 1, 2147483647));
    return html`<p>${t('archi.changes.itil.note')}</p>
      ${this.traceError ? html`<p class="warning">${t('archi.changes.itil.error')}</p>` : nothing}
      <nav>
        <input type="search" aria-label=${t('archi.changes.itil.search')} placeholder=${t('archi.changes.itil.search')}
          .value=${this.query} @input=${(e: Event) => { this.query = (e.target as HTMLInputElement).value; this.moveTo(0); }}/>
        <span role="status">${page.length ? this.start + 1 : 0}–${this.start + page.length} / ${matches.length}</span>
        <button ?disabled=${!this.start} @click=${() => this.moveTo(this.start - size)}>${t('archi.life.previous')}</button>
        <button ?disabled=${this.start + size >= matches.length} @click=${() => this.moveTo(this.start + size)}>${t('archi.life.next')}</button>
      </nav><section>${page.map(row => this.row(row, now))}</section>`;
  }

  override render() {
    if (!this.available) return nothing;
    return html`<button aria-expanded=${this.open} @click=${this.toggle}>${t('archi.changes.itil.title')}</button>
      ${this.open ? this.rows ? this.list(this.rows) : html`<p role="status">${t(this.rows === null
        ? 'archi.changes.itil.invalid' : 'archi.deployments.loading')}</p>` : nothing}`;
  }
}
