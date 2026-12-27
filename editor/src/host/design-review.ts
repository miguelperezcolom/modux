import './design-revisions.js';
import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { keyed } from 'lit/directives/keyed.js';
import { assignments, linkedCriteria, newAnalysis, reviewDesign, title, type Review, type Assignment } from '../store/design-review.js';
import type { ModelStore } from '../store/store.js';

/** The dialog never changes the catalog. Only a reviewed command batch reaches the IDE. */
@customElement('modux-design-review')
export class DesignReview extends LitElement {
  @property({ attribute: false }) store!: ModelStore;
  @property({ attribute: false }) commit!: (review: Review) => Promise<void>;
  @state() private mode = '';
  @state() private selected = '';
  @state() private creating = false;
  @state() private preview?: Review;
  @state() private error = '';
  @state() private busy = false;

  static styles = css`
    dialog { color:#172939; background:#f6f8fb; border:1px solid #cbd5e1; padding:0; border-radius:12px;
      width:min(1100px,94vw); max-height:90vh; font:14px/1.45 system-ui; }
    dialog::backdrop { background:#14264066; }
    header,footer,.row { display:flex; align-items:center; gap:12px; flex-wrap:wrap }
    header,footer { position:sticky; padding:14px 20px; background:white; z-index:1; }
    header { top:0; border-bottom:1px solid #d5dfe6 } footer { bottom:0; border-top:1px solid #d5dfe6 }
    h2 { font-size:17px; margin:0 auto 0 0 }
    form,article { padding:16px 20px }
    fieldset { margin:12px 0; background:white; border:1px solid #d5dfe6; border-radius:8px; padding:12px }
    legend { color:#164e63; font-weight:650 }
    label { flex:1; min-width:125px; color:#334155; display:block }
    input,textarea,select,button { border:1px solid #94a3b8; border-radius:6px; background:white; padding:7px; color:#183852; font:inherit }
    input:not([type=checkbox]),textarea,select { width:100%; box-sizing:border-box; margin:3px 0 6px }
    button { cursor:pointer; padding:7px 14px } button.primary { background:#155e75; color:white }
    [role=alert] { color:#9f1239; flex:1 } p { margin:8px 0 } li { white-space:pre-wrap }
  `;

  private opening = 0;
  open() {
    this.opening++;
    this.requestUpdate();
    this.creating = !this.store.all('functionalAnalyses').length;
    this.selected = '';
    this.mode = '';
    this.preview = undefined;
    this.error = '';
    this.renderRoot.querySelector('dialog')!.showModal();
  }

  private get analysis() {
    return this.store.get('functionalAnalyses', this.selected) ?? this.store.all('functionalAnalyses')[0];
  }

  private prepare() {
    this.error = '';
    try {
      const data = new FormData(this.renderRoot.querySelector('form')!);
      const read = (key: string) => String(data.get(key) ?? '').trim();
      this.preview = this.creating ? newAnalysis(this.store, read('name'), read('objective'), read('rows'))
        : reviewDesign(this.store, { analysisId: this.analysis.id, result: read('result'), scope: read('scope'),
          event: read('event'), assignments: assignments(this.store, this.analysis).map(row => ({
            id: row.id, context: read('context'+row.id), service: read('service'+row.id), port: read('port'+row.id),
            role: read('role'+row.id), exposure: read('exposure'+row.id) as Assignment['exposure'],
            fields: read('fields'+row.id), idempotent: data.has('idempotent'+row.id),
          })) });
    } catch (e) { this.error = (e as Error).message; }
  }

  private async apply() {
    if (!this.preview || this.busy) return;
    this.busy = true;
    try {
      await this.commit(this.preview);
      this.preview = undefined;
      this.renderRoot.querySelector('form')!.reset();
      if (this.creating) {
        this.selected = this.store.all('functionalAnalyses').at(-1)!.id;
        this.creating = false;
      } else this.renderRoot.querySelector('dialog')!.close();
    } catch (e) { this.error = (e as Error).message; }
    finally { this.busy = false; }
  }

  private cases() {
    const analysis = this.analysis;
    if (!analysis) return nothing;
    return html`
      <label>Analysis<select @change=${(e: Event) => { this.selected = (e.target as HTMLSelectElement).value; this.error = ''; }}>
        ${this.store.all('functionalAnalyses').map(a => html`<option value=${a.id} ?selected=${a.id === analysis.id}>${title(a)}</option>`)}
      </select></label>
      <p>${analysis.objective}</p>
      <div class="row"><label>Output fields<input name="result" placeholder="status total:number"></label>
        <label>Additional scope field<input name="scope" placeholder="propertyId"></label>
        <label>Event suffix (optional)<input name="event" placeholder="Changed"></label></div>
      <p>Inputs include tenantId and requestId. The additional scope also appears in outputs and event payloads.
        Authorization by scope still needs a service policy. Separate fields with spaces.</p>
      ${['roles','boundedContexts','services'].map(type => html`<datalist id=${type}>
        ${this.store.all(type).map(x => html`<option value=${title(x)}></option>`)}</datalist>`)}
      ${assignments(this.store, analysis).map(row => {
        const uc = this.store.get('useCases',row.id);
        const criteria = linkedCriteria(this.store,row.id);
        return html`<fieldset><legend>${uc ? title(uc) : row.id}</legend>
          <p>${criteria}</p>
          ${uc?.description && criteria && uc.description !== criteria ? html`<p>Review description separately: ${uc.description}</p>` : nothing}
          <div class="row">
            <label>Service<input name=${'service'+row.id} list="services" .value=${row.service}></label>
            <label>Port<input type="number" name=${'port'+row.id} .value=${row.port}></label>
            <label>Context<input name=${'context'+row.id} list="boundedContexts" .value=${row.context}></label>
            <label>Role<input name=${'role'+row.id} list="roles" .value=${row.role}></label>
          </div><div class="row">
            <label>Exposure<select name=${'exposure'+row.id}><option value="internal">Internal</option>
              <option value="rest">REST only</option><option value="screen">User interface</option></select></label>
            <label>Input fields<input name=${'fields'+row.id} placeholder="units:integer"></label>
            <label><input type="checkbox" name=${'idempotent'+row.id}>Declare requestId as idempotency key</label>
          </div></fieldset>`;
      })}`;
  }

  override render() {
    return html`<dialog aria-label="Design review" @keydown=${(e: Event) => e.stopPropagation()}>
      <header><h2>Design review</h2>
        ${!this.preview ? ['', 'Compare', 'Architecture'].map(tab => html`<button class=${tab === this.mode ? 'primary' : ''}
          @click=${() => {this.mode = tab; this.error = '';}}>${tab || 'Contracts'}</button>`) : nothing}
        ${!this.mode && !this.preview && this.store.all('functionalAnalyses').length ? html`
          <button @click=${() => { this.creating = !this.creating; this.error = ''; }}>${this.creating ? 'Services and contracts' : 'New analysis'}</button>` : nothing}
        <button ?disabled=${this.busy} @click=${() => this.renderRoot.querySelector('dialog')!.close()}>Close</button>
      </header>
      ${this.mode ? keyed(this.mode,html`<modux-design-revisions .mode=${this.mode} .store=${this.store}
        .commit=${this.commit}></modux-design-revisions>`) : nothing}
      <div ?hidden=${!!this.mode}>
      <form ?hidden=${!!this.preview} @submit=${(e: Event) => e.preventDefault()}>
        ${keyed(this.opening + '/' + (this.creating ? 'new' : this.analysis?.id), this.creating ? html`
          <label>Analysis title<input name="name"></label><label>Objective<input name="objective"></label>
          <label>One requirement per line · code | use case | acceptance criterion | optional NFR category
            <textarea name="rows" rows="8" placeholder="ORD01 | Sell | Sell a seat"></textarea></label>` : this.cases())}
      </form>
      ${this.preview ? html`<article><strong>Proposed catalog changes</strong><ul>
        ${this.preview.lines.map(line => html`<li>${line}</li>`)}</ul></article>` : nothing}
      <footer><span role="alert">${this.error}</span>
        ${this.preview ? html`<button ?disabled=${this.busy} @click=${() => { this.preview = undefined; this.error = ''; }}>Edit</button>
          <button class="primary" ?disabled=${this.busy} @click=${this.apply}>Apply</button>`
          : html`<button class="primary" @click=${this.prepare}>Preview</button>`}
      </footer></div></dialog>`;
  }
}
