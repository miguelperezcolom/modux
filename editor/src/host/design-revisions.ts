import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { keyed } from 'lit/directives/keyed.js';
import { hostBridge, listViews, readOnlyFileSystem, resolveProject } from './ide-fs.js';
import { loadTree } from '../store/tree.js';
import { type ModelStore, asList } from '../store/store.js';
import { title, type Review } from '../store/design-review.js';
import { choices, compareAnalysis, sections, architecture } from '../store/revisions.js';

@customElement('modux-design-revisions')
export class Revisions extends LitElement {
  @property({attribute:false}) store!: ModelStore;
  @property({attribute:false}) commit!: (review: Review) => Promise<void>;
  @property() mode = '';
  @state() private reference?: ModelStore;
  @state() private query = '';
  @state() private origin = '';
  @state() private loaded = false;
  @state() private files: string[] = [];
  @state() private previous = '';
  @state() private message = '';
  @state() private draft?: Review;
  @state() private busy = false;

  static styles = css`
    :host {display:block;padding:18px}
    .row {display:flex;flex-wrap:wrap;gap:12px;align-items:end;margin-bottom:12px}
    .row label {flex:1;min-width:170px}
    input:not([type=checkbox]),select {display:block;width:100%;margin-top:5px}
    input,button,select {font:inherit;padding:7px;box-sizing:border-box;border:1px solid #94a3b8;border-radius:6px;background:white}
    button {cursor:pointer;color:#155e75} .item {display:block;border-top:1px solid #dde4ee;padding:10px;overflow-wrap:anywhere}
    [role=alert] {white-space:pre-wrap;color:#9f1239}
  `;

  private async run(action: () => void | Promise<void>) {
    if (this.busy) return;
    this.busy = true;
    this.message = '';
    try { await action(); } catch (e) { this.message = (e as Error).message; }
    finally { this.busy = false; }
  }

  private async load() {
    this.reference = undefined;
    const path = this.renderRoot.querySelector<HTMLInputElement>('[name=reference]')!.value.trim();
    const bridge = hostBridge()!;
    const root = path && await resolveProject(bridge,{path});
    if (!root) throw Error('No catalog found at this path.');
    this.reference = await loadTree(readOnlyFileSystem(bridge,root),'');
    this.origin = 'Reference';
  }

  private compare() {
    return html`<div class="row"><label>Read-only project path<input name="reference"></label>
      <button @click=${() => this.run(() => this.load())}>Load reference</button></div>
      <div class="row"><label>Title or requirement code<input type="search" @input=${(e:Event) => this.query=(e.target as HTMLInputElement).value}></label>
      <label>Origin<select .value=${this.origin} @change=${(e:Event) => this.origin=(e.target as HTMLSelectElement).value}>
        <option value="">All</option><option>Local</option><option>Reference</option></select></label></div>
      ${choices(this.store,this.reference,this.query,this.origin).map(x => html`<div class="item">${x.label}
        ${x.store === this.reference ? html`<button @click=${() => this.run(() => {
          this.draft = compareAnalysis(this.store,x.store,x.item);
        })}>Compare</button>` : nothing}</div>`)}`;
  }

  private architecture() {
    const previous = this.store.get('hlas',this.previous);
    const old = sections(previous).map(s => s.view);
    return html`<div class="row"><label>Previous architecture<select @change=${(e:Event) => this.previous=(e.target as HTMLSelectElement).value}>
      <option value="">New design</option>${this.store.all('hlas').map(h => html`<option value=${h.id}>${title(h)}</option>`)}
      </select></label><button @click=${() => this.run(async () => {
        this.loaded = false;
        this.files = (await listViews(hostBridge()!)).map(v => v.file);
        this.loaded = true;
        if (!this.files.length) this.message = 'No views found.';
      })}>Refresh views</button></div>
      ${keyed(this.previous,html`<form @submit=${(e:Event) => e.preventDefault()}>
        <div class="row"><label>New revision title<input name="title"></label>
          <label>Summary<input name="summary" .value=${String(previous?.summary ?? '')}></label></div>
        <strong>Analyses</strong>
        ${this.store.all('functionalAnalyses').map(a => html`<label class="item"><input type="checkbox" name="analysis"
          value=${a.id} ?checked=${asList(previous?.analysisIds).includes(a.id)}>${title(a)}</label>`)}
        <strong>Views</strong>
        ${this.loaded && old.filter(v => !this.files.includes(v)).map(v => html`<p>Unavailable · ${v}</p>`)}
        ${this.files.map(v => html`<label class="item"><input type="checkbox" name="file" value=${v}
          ?checked=${old.includes(v)}>${old.includes(v) ? 'Existing' : 'Available'} · ${v}</label>`)}
        <button type="button" ?disabled=${!this.loaded} @click=${() => this.run(() => {
          const values = new FormData(this.renderRoot.querySelector('form')!);
          this.draft = architecture(this.store,previous,String(values.get('title')).trim(),String(values.get('summary')).trim(),
            values.getAll('analysis').map(String),values.getAll('file').map(String),this.files);
        })}>Preview revision</button></form>`)}`;
  }

  override render() {
    return html`<div role="alert">${this.message}</div>
      <div ?hidden=${!!this.draft}>${this.mode === 'Compare' ? this.compare() : this.architecture()}</div>
      ${this.draft ? html`<strong>${this.draft.commands.length} changes</strong>
        ${this.draft.lines.map(line => html`<div class="item">${line}</div>`)}
        <button ?disabled=${this.busy} @click=${() => this.draft = undefined}>Back</button>
        ${this.draft.commands.length ? html`<button ?disabled=${this.busy} @click=${() => this.run(async () => {
          await this.commit(this.draft!);
          this.draft = undefined;
          this.message = 'Applied to the local catalog.';
        })}>Apply</button>` : nothing}` : nothing}`;
  }
}
