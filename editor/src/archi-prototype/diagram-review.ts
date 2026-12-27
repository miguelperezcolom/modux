import { LitElement, css, html, nothing } from 'lit';
import { customElement, state } from 'lit/decorators.js';
import { t } from '../i18n/index.js';
import { hostBridge, viewFile } from '../host/ide-fs.js';
import type { Scene } from '../scene.js';
import type { ModelStore } from '../store/store.js';
import { capture, colors, compare, folder, readSnapshot, type DiagramBaseline } from './diagram-baseline.js';

const valid = /^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$/;

@customElement('modux-diagram-review')
export class DiagramReview extends LitElement {
  static styles = css`
    :host { position:absolute; }
    dialog { font: 14px system-ui; width: min(1150px,90vw); border: none; border-radius: 12px; color: #172033; padding: 20px; }
    dialog::backdrop { background: #0f172a66; }
    header, footer, nav { display:flex; align-items:center; gap: 8px; flex-wrap:wrap; }
    h2 { font-size: 19px; margin:0 auto 0 0; }
    button, select, input { padding:7px 10px; font:inherit; border:1px solid #cbd5e1; border-radius:6px; background:white; }
    button { cursor:pointer; }
    button[aria-pressed=true], button.primary { color:white; background:#1d4ed8; }
    button:disabled { opacity:.5; cursor:default; }
    section { display:grid; grid-template-columns: minmax(0,1fr) min(30%,320px); height:52vh; margin:14px 0; border:1px solid #cbd5e1; }
    modux-canvas { display:block; min-width:0; height:100%; overflow:hidden; }
    aside { overflow:auto; background:#f8fafc; padding:12px; overflow-wrap:anywhere; }
    aside div { margin: 8px 0; }
    b { border-radius:4px; display:inline-block; padding:3px 6px; font-size:12px; }
    p { color:#475569; }
    [role=alert] { color:#9f1239; }
  `;
  @state() private current?: DiagramBaseline;
  @state() private previous?: DiagramBaseline;
  @state() private names: string[] = [];
  @state() private name = '';
  @state() private selected = '';
  @state() private mode: 'before' | 'diff' | 'after' = 'diff';
  @state() private busy = false;
  @state() private failed = false;
  private path = '';

  async show(scene: Scene, store: ModelStore) {
    if (this.busy) return;
    this.previous = this.current = undefined;
    this.names = [];
    this.name = this.selected = '';
    this.mode = 'diff';
    this.renderRoot.querySelector('dialog')!.showModal();
    await this.run(async () => {
      const bridge = hostBridge()!;
      const view = await viewFile(bridge);
      if (!view) throw new Error('Missing view path');
      this.path = await folder(view);
      this.current = await capture(view, scene, store);
      const files = await bridge({ op: 'list', path: this.path }) as string[];
      this.names = files.filter(f => f.endsWith('.json') && valid.test(f.slice(0, -5))).map(f => f.slice(0,-5)).sort();
      if (this.names.length) await this.load(this.names.at(-1)!);
    });
  }

  private async run(task: () => Promise<void>) {
    this.busy = true;
    this.failed = false;
    try { await task(); } catch { this.failed = true; }
    finally { this.busy = false; }
  }

  private async load(name: string) {
    if (!this.names.includes(name)) return;
    this.previous = undefined;
    this.selected = name;
    const raw = await hostBridge()!({ op: 'read', path: this.path + '/' + name + '.json' });
    this.previous = readSnapshot(String(raw), this.current!.view);
  }

  private async save() {
    const name = this.name.trim();
    if (!valid.test(name) || !this.current || this.busy || this.names.includes(name)) return;
    await this.run(async () => {
      const path = this.path + '/' + name + '.json';
      const bridge = hostBridge()!;
      if (await bridge({ op: 'exists', path })) throw new Error('Already exists');
      await bridge({ op: 'flush', writes: [{ path, content: JSON.stringify(this.current, null, 2) + '\n' }], deletes: [] });
      this.names = [...this.names, name].sort();
      this.name = '';
      await this.load(name);
    });
  }

  protected updated() {
    requestAnimationFrame(() => this.renderRoot.querySelector('modux-canvas')?.fit());
  }

  private comparison(before: DiagramBaseline, after: DiagramBaseline) {
    const diff = compare(before, after);
    const image = this.mode === 'diff' ? diff : this.mode === 'before' ? before : after;
    const scene: Scene = {
      nodes: image.nodes.map(n => ({ ...n, fill: 'fill' in n ? String(n.fill) : '#e0edff' })),
      edges: image.edges.map((e, i) => {
        const status = 'status' in e ? e.status : null;
        return { ...e, id: String(i), arrow: true, dashed: status === 'removed',
          color: status === 'added' ? '#15803d' : status === 'removed' ? '#b91c1c' : '#64748b' };
      }),
    };
    return html`<nav>
      ${(['before','diff','after'] as const).map(mode => html`<button data-mode=${mode} aria-pressed=${mode === this.mode}
        @click=${() => { this.mode = mode; }}>${t(`archi.review.${mode}`)}</button>`)}
      ${(['added','modified','removed'] as const).map(k => html`<b style=${'background:' + colors[k]}>${t(`archi.review.${k}`)} · ${diff.changes.filter(c => c.status === k).length}</b>`)}
    </nav>
    <section><modux-canvas inert .scene=${scene}></modux-canvas>
      <aside>${diff.changes.length ? diff.changes.map(c => html`<div data-change=${c.status}>
        <b style=${'background:' + colors[c.status]}>${t(`archi.review.${c.status}`)}</b> ${c.label}</div>`) : t('archi.review.same')}</aside>
    </section>`;
  }

  render() {
    return html`<dialog aria-labelledby="review-title" @keydown=${(e: KeyboardEvent) => e.stopPropagation()}>
      <header><h2 id="review-title">${t('archi.review.title')}</h2>
      ${this.names.length ? html`<select aria-label=${t('archi.review.version')} ?disabled=${this.busy}
        @change=${(e: Event) => this.run(() => this.load((e.target as HTMLSelectElement).value))}>
        ${this.names.map(n => html`<option .selected=${n === this.selected}>${n}</option>`)}</select>` : nothing}
      <button @click=${() => this.renderRoot.querySelector('dialog')!.close()}>${t('archi.changes.close')}</button></header>
      <p>${t('archi.review.help')}</p>
      ${this.failed ? html`<p role="alert">${t('archi.review.error')}</p>` : nothing}
      ${this.current && this.previous ? this.comparison(this.previous, this.current) : nothing}
      <footer><input placeholder="v1.0" maxlength="80" aria-label=${t('archi.review.version')} .value=${this.name} ?disabled=${this.busy}
        @input=${(e: Event) => { this.name = (e.target as HTMLInputElement).value; }}/>
        <button class="primary" ?disabled=${this.busy || !this.current || !valid.test(this.name.trim()) || this.names.includes(this.name.trim())}
          @click=${this.save}>${t('archi.review.save')}</button></footer>
    </dialog>`;
  }
}
