/** A workshop, next to the canvas: notes in the order things happen, and turning them into elements. */
import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import type { ModuxCommand } from '../commands.js';
import { LanguageController, t } from '../i18n/index.js';
import { rootDef } from '../store/schema.js';
import { conversions, key, notesIn, notesOf, SKETCH_KINDS, type Settles, type SketchKind, type SketchNote } from '../store/sketches.js';
import type { ModelStore } from '../store/store.js';
import { typeLabel } from './all-fields.js';

const target = (e: Event) => e.target as HTMLInputElement;
let last = 0;
/** Several may be written in the same instant. */
const nextId = () => `n${(last = Math.max(Date.now(), last + 1)).toString(36)}`;

@customElement('modux-workshop')
export class ModuxWorkshop extends LitElement {
  static override styles = css`
    :host { position: fixed; left: 0; right: 0; bottom: 0; z-index: 55; font: 12px ui-sans-serif, system-ui; color: #0f172a; }
    .box { background: #fff; border-top: 2px solid #94a3b8; max-height: 60vh; display: flex; flex-direction: column; gap: 8px; padding: 8px 16px 12px; box-shadow: 0 -8px 24px #0f172a22; }
    header, .write { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; } .title { font: inherit; font-size: 14px; font-weight: 600; width: 240px; border: 1px solid transparent; border-radius: 4px; padding: 3px 5px; background: none; color: inherit; } .title:hover, .title:focus { border-color: #94a3b8; } .grow { flex: 1; } .soft { color: #475569; }
    .notes { overflow: auto; display: flex; flex-wrap: wrap; gap: 8px; align-items: stretch; padding: 3px; }
    .note { box-sizing: border-box; width: 168px; min-height: 92px; border: 1px solid; border-radius: 3px; padding: 5px 7px; display: flex; flex-direction: column; gap: 4px; }
    .note.sketch { border-style: dashed; } .note.on { outline: 2px solid #2563eb; outline-offset: 1px; }
    .top { display: flex; align-items: center; gap: 4px; } .top select, .top small { flex: 1; min-width: 0; color: #334155; }
    .top select { border: 0; background: none; font: inherit; padding: 0; } .top input { margin: 0; }
    .note textarea { flex: 1; border: 0; background: none; font: inherit; font-weight: 600; resize: none; padding: 0; min-height: 40px; color: inherit; }
    .note .name { flex: 1; text-align: left; border: 0; background: none; padding: 0; font: inherit; font-weight: 600; cursor: pointer; color: inherit; overflow-wrap: anywhere; }
    .note button:not(.name) { border: 0; background: none; padding: 0 3px; font: inherit; cursor: pointer; color: #334155; } .foot { display: flex; gap: 4px; flex-wrap: wrap; } .foot button { text-decoration: underline; }
    .EVENT { background: #fdba74; border-color: #c2410c; } .COMMAND { background: #bfdbfe; border-color: #1d4ed8; } .POLICY { background: #e9d5ff; border-color: #7e22ce; }
    .ACTOR { background: #fef9c3; border-color: #a16207; } .AGGREGATE { background: #fde047; border-color: #854d0e; } .READ_MODEL { background: #bbf7d0; border-color: #15803d; }
    .EXTERNAL_SYSTEM { background: #fbcfe8; border-color: #be185d; } .HOTSPOT { background: #fecaca; border-color: #b91c1c; }
    .write textarea { flex: 1; min-width: 240px; font: inherit; padding: 5px 7px; border: 1px solid #94a3b8; border-radius: 4px; resize: vertical; height: 30px; box-sizing: border-box; }
    header button, .write button, header select, .write select { font: inherit; padding: 3px 10px; border: 1px solid #94a3b8; border-radius: 4px; background: #f8fafc; cursor: pointer; } .main { background: #2563eb !important; border-color: #1d4ed8 !important; color: #fff; }
    button:disabled { opacity: .5; cursor: default; } :is(button, textarea, select, input):focus-visible { outline: 2px solid #2563eb; outline-offset: 1px; } p { margin: 0; }`;
  @property({ attribute: false }) store!: ModelStore;
  /** Changes with the model: the store is always the same one. */
  @property({ attribute: false }) version: unknown;
  @property() workshopId = '';
  @state() private kind: SketchKind = 'EVENT';
  @state() private chosen = new Set<string>();
  @state() private draw = true;
  @state() private said = '';
  protected language = new LanguageController(this);

  override willUpdate(changed: Map<string, unknown>) { if (changed.has('workshopId')) { this.chosen = new Set(); this.said = ''; } }
  private tell(name: string, detail: unknown = null) { this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true })); }
  private run(command: ModuxCommand) { this.tell('modux-command', { command }); }
  private set(path: (string | number)[], value: unknown) { this.run({ kind: 'set-element-field', type: 'workshops', id: this.workshopId, path, value } as ModuxCommand); }

  private write(area: HTMLTextAreaElement) {
    const notes = notesIn(area.value, this.kind);
    area.value = '';
    if (notes.length) this.run({ kind: 'add-sketches', id: this.workshopId, notes: notes.map((n) => ({ id: nextId(), ...n })) });
  }
  private convert(notes: SketchNote[], settles?: Settles) {
    const { done, left } = conversions(this.store, notes, settles);
    if (done.length) {
      this.run({ kind: 'convert-sketches', id: this.workshopId, noteIds: done.map((d) => d.noteId), ...(settles ? { settles } : {}) });
      // in the same gesture, so that undo takes back both
      if (this.draw && !settles) this.tell('sketches-drawn', [...new Map(done.map((d) => [d.elementId, d])).values()]);
    }
    const made = done.filter((d) => d.isNew).length;
    this.said = [made && t('archi.sketch.made', { n: made }), done.length - made && t('archi.sketch.linked', { n: done.length - made }),
      left.length && t('archi.sketch.left', { names: left.map((n) => `«${n.text}»`).join(', ') })].filter(Boolean).join(' ');
    this.chosen = new Set();
  }
  private move(notes: SketchNote[], i: number, by: -1 | 1) {
    const next = [...notes];
    [next[i], next[i + by]] = [next[i + by], next[i]];
    this.set(['notes'], next);
  }

  private review(id: string) {
    const uc = this.store.get('useCases', id);
    if (!uc) return nothing;
    const gaps = [];
    if (!this.store.findByListMember('boundedContexts', 'useCaseIds', id)) gaps.push(t('archi.sketch.noOwner'));
    if (!Array.isArray(uc.steps) || !uc.steps.length) gaps.push(t('archi.sketch.noSteps'));
    if (!Array.isArray(uc.scenarios) || !uc.scenarios.length) gaps.push(t('archi.sketch.noScenarios'));
    return html`<small>${gaps.join(' · ')}</small>
      <button data-review-command @click=${() => {
        this.tell('sketch-review', id);
        this.tell('workshop-closed');
      }}>${t('archi.sketch.review')}</button>`;
  }

  private note(n: SketchNote, i: number, notes: SketchNote[], element: { name: string; type: string } | undefined) {
    // as it was written, unless the element has been given another name
    const name = element && key(element.name) !== key(n.text) ? element.name : n.text, on = this.chosen.has(n.id);
    return html`<div class="note ${n.kind} ${element ? '' : 'sketch'} ${on ? 'on' : ''}" role="listitem">
      <div class="top">${element ? html`<small>✓ ${n.kind === 'HOTSPOT' ? typeLabel(rootDef(element.type) ?? element.type) : t(`archi.sketch.${n.kind}`)}</small>` : html`
        ${n.kind === 'HOTSPOT' ? nothing : html`<input type="checkbox" aria-label=${t('archi.sketch.choose', { name })} .checked=${on} @change=${() => {
          const next = new Set(this.chosen); if (!next.delete(n.id)) next.add(n.id); this.chosen = next;
        }} />`}
        <select aria-label=${t('archi.sketch.kindOf', { name })} @change=${(e: Event) => this.set(['notes', n.id, 'kind'], target(e).value)}>
          ${SKETCH_KINDS.map((k) => html`<option value=${k} ?selected=${k === n.kind}>${t(`archi.sketch.${k}`)}</option>`)}</select>`}
        <button title=${t('archi.sketch.before', { name })} ?disabled=${!i} @click=${() => this.move(notes, i, -1)}>‹</button>
        <button title=${t('archi.sketch.after', { name })} ?disabled=${i === notes.length - 1} @click=${() => this.move(notes, i, 1)}>›</button>
        <button title=${t('archi.sketch.remove', { name })} @click=${() => this.run({ kind: 'remove-piece', type: 'workshops', id: this.workshopId, list: 'notes', pieceId: n.id })}>✕</button></div>
      ${element ? html`<button class="name" title=${n.text} @click=${() => this.tell('sketch-element-chosen', n.elementId)}>${name}</button>`
        : html`<textarea aria-label=${t('archi.sketch.text', { name })} .value=${n.text} @keydown=${(e: KeyboardEvent) => { e.stopPropagation(); if (e.key === 'Enter') { e.preventDefault(); target(e).blur(); } }}
            @change=${(e: Event) => { const text = target(e).value.trim(); if (text) this.set(['notes', n.id, 'text'], text); else target(e).value = n.text; }}></textarea>`}
      ${element?.type === 'useCases' && n.elementId ? this.review(n.elementId) : nothing}
      ${!element && n.kind === 'HOTSPOT' ? html`<div class="foot">
        <button @click=${() => this.convert([n], 'requirements')}>${t('archi.sketch.toRequirement')}</button>
        <button @click=${() => this.convert([n], 'decisions')}>${t('archi.sketch.toDecision')}</button></div>` : nothing}
    </div>`;
  }

  override render() {
    const workshop = this.store.get('workshops', this.workshopId);
    if (!workshop) return nothing;
    const notes = notesOf(workshop), contexts = this.store.all('boundedContexts');
    const elements = new Map(this.store.types().flatMap((type) => this.store.all(type).map((e) => [e.id, { name: String(e.title || e.name || e.id), type }] as const)));
    const sketches = notes.filter((n) => !(n.elementId && elements.has(n.elementId)) && n.kind !== 'HOTSPOT');
    const now = this.chosen.size ? sketches.filter((n) => this.chosen.has(n.id)) : sketches;
    return html`<div class="box" role="region" aria-label=${t('archi.sketch.board')} @keydown=${(e: Event) => e.stopPropagation()}>
      <header><input class="title" aria-label=${t('archi.props.name')} .value=${String(workshop.name ?? '')} @keydown=${(e: KeyboardEvent) => { if (e.key === 'Enter') target(e).blur(); }}
          @change=${(e: Event) => this.set(['name'], target(e).value.trim() || undefined)} />
        <label>${t('archi.sketch.context')} <select aria-label=${t('archi.sketch.context')} title=${t('archi.sketch.contextHint')}
          @change=${(e: Event) => this.run({ kind: 'set-sketches-context', id: this.workshopId, boundedContextId: target(e).value || undefined })}>
          <option value="" ?selected=${!workshop.boundedContextId}>${t('archi.sketch.noContext')}</option>
          ${contexts.map((c) => html`<option value=${c.id} ?selected=${c.id === workshop.boundedContextId}>${c.name ?? c.id}</option>`)}</select></label>
        <button class="main" ?disabled=${!now.length} @click=${() => this.convert(now)}>${t(this.chosen.size ? 'archi.sketch.convertChosen' : 'archi.sketch.convertAll', { n: now.length })}</button>
        <label><input type="checkbox" .checked=${this.draw} @change=${(e: Event) => (this.draw = target(e).checked)} /> ${t('archi.sketch.draw')}</label>
        <span class="soft" role="status">${this.said}</span><span class="grow"></span>
        <button @click=${() => this.tell('workshop-closed')}>${t('archi.changes.close')}</button></header>
      ${notes.length ? html`<div class="notes" role="list">${notes.map((n, i) => this.note(n, i, notes, n.elementId ? elements.get(n.elementId) : undefined))}</div>` : html`<p class="soft">${t('archi.sketch.empty')}</p>`}
      <div class="write"><select aria-label=${t('archi.sketch.kind')} @change=${(e: Event) => (this.kind = target(e).value as SketchKind)}>
          ${SKETCH_KINDS.map((k) => html`<option value=${k} ?selected=${k === this.kind}>${t(`archi.sketch.${k}`)}</option>`)}</select>
        <textarea aria-label=${t('archi.sketch.new')} placeholder=${t('archi.sketch.newHint')} @keydown=${(e: KeyboardEvent) => {
          if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); this.write(e.target as HTMLTextAreaElement); }
        }}></textarea></div>
    </div>`;
  }
}
