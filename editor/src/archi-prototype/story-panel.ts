/** A domain story, next to the canvas: told sentence by sentence, drawn as it is told, played, and turned into elements. */
import { LitElement, css, html, nothing, svg } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import type { ModuxCommand } from '../commands.js';
import { LanguageController, t } from '../i18n/index.js';
import { readEgon } from '../store/egon.js';
import { key, notesOf, STORY_KINDS, type SketchNote } from '../store/sketches.js';
import { isElsewhere, sentenceFrom, sentencesOf, storyConversions, type Sentence, type StoryStep } from '../store/stories.js';
import type { ModelStore } from '../store/store.js';
import { layStory, type StoryDrawing, type StoryLine, type StoryNode } from './story-layout.js';

const target = (e: Event) => e.target as HTMLInputElement;
let last = 0;
/** Several may be written in the same instant. */
const nextId = () => `s${(last = Math.max(Date.now(), last + 1)).toString(36)}`;

@customElement('modux-story')
export class ModuxStory extends LitElement {
  static override styles = css`
    :host { position: fixed; left: 0; right: 0; bottom: 0; z-index: 55; font: 12px ui-sans-serif, system-ui; color: #0f172a; }
    .box { background: #fff; border-top: 2px solid #94a3b8; height: 62vh; display: flex; flex-direction: column; gap: 8px; padding: 8px 16px 12px; box-shadow: 0 -8px 24px #0f172a22; box-sizing: border-box; }
    header, .write, .cast { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; } .title { font: inherit; font-size: 14px; font-weight: 600; width: 260px; border: 1px solid transparent; border-radius: 4px; padding: 3px 5px; background: none; color: inherit; } .title:hover, .title:focus { border-color: #94a3b8; }
    .grow { flex: 1; } .soft { color: #475569; } p { margin: 0; }
    .told { flex: 1; min-height: 0; display: flex; gap: 12px; } .drawing { flex: 3; overflow: auto; border: 1px solid #e2e8f0; border-radius: 4px; background: #fcfdff; } .drawing svg { display: block; margin: 8px; } ol { flex: 2; min-width: 380px; overflow: auto; margin: 0; padding: 0; list-style: none; display: flex; flex-direction: column; gap: 4px; }
    li { display: flex; align-items: center; gap: 4px; flex-wrap: wrap; border: 1px dashed #94a3b8; border-radius: 4px; padding: 3px 6px; } li.done { border-style: solid; background: #f8fafc; } li.now { outline: 2px solid #2563eb; } li > b { min-width: 18px; text-align: right; } li input:not([type]) { width: 96px; }
    li small { flex-basis: 100%; color: #475569; padding-left: 22px; }
    :is(li, .cast) :is(input:not([type]), select) { font: inherit; padding: 2px 4px; border: 1px solid #cbd5e1; border-radius: 3px; background: #fff; max-width: 130px; color: inherit; } :is(li, .cast) button { border: 0; background: none; padding: 0 3px; font: inherit; cursor: pointer; color: #1d4ed8; }
    .cast { max-height: 62px; overflow: auto; } .who { display: inline-flex; align-items: center; gap: 2px; border: 1px dashed #94a3b8; border-radius: 12px; padding: 1px 8px; } .who.done { border-style: solid; background: #f1f5f9; }
    .write input { font: inherit; padding: 5px 7px; border: 1px solid #94a3b8; border-radius: 4px; min-width: 90px; flex: 1; }
    header button, .write button, header select { font: inherit; padding: 3px 10px; border: 1px solid #94a3b8; border-radius: 4px; background: #f8fafc; cursor: pointer; } .main { background: #2563eb !important; border-color: #1d4ed8 !important; color: #fff; }
    button:disabled { opacity: .5; cursor: default; } :is(button, select, input, .node):focus-visible { outline: 2px solid #2563eb; outline-offset: 1px; }
    .node text { font-weight: 600; text-anchor: middle; } .node .shape { fill: #fff; stroke: #334155; stroke-width: 1.5; } .node.done .shape { fill: #dbeafe; stroke: #1d4ed8; } .node.done { cursor: pointer; }
    .line path { fill: none; stroke: #64748b; stroke-width: 1.4; } .line text { fill: #0f172a; text-anchor: middle; } .line rect { fill: #fcfdff; } .line.now path { stroke: #2563eb; stroke-width: 2.6; } .line.now text { fill: #1d4ed8; font-weight: 700; } .node.now .shape { stroke: #2563eb; stroke-width: 3; }`;
  @property({ attribute: false }) store!: ModelStore;
  /** Changes with the model: the store is always the same one. */
  @property({ attribute: false }) version: unknown;
  @property() storyId = '';
  @state() private chosen = new Set<string>();
  @state() private draw = true;
  @state() private said = '';
  /** The sentence being told, while it is played. */
  @state() private playing: number | null = null;
  @state() private drawing: StoryDrawing = { nodes: [], lines: [], w: 0, h: 0 };
  private drawn = '';
  protected language = new LanguageController(this);

  override willUpdate(changed: Map<string, unknown>) {
    if (changed.has('storyId')) { this.chosen = new Set(); this.said = ''; this.playing = null; }
    const story = this.store.get('stories', this.storyId), notes = notesOf(story), sentences = sentencesOf(story);
    if (this.playing !== null) this.playing = sentences.length ? Math.min(this.playing, sentences.length - 1) : null;
    // only what is told moves the drawing: not what it becomes
    const told = JSON.stringify([notes.map((n) => [n.id, n.kind, n.text]), sentences.map((s) => [s.id, s.actorNoteId, s.activity, s.objectNoteId, s.then])]);
    if (told === this.drawn) return;
    this.drawn = told;
    void layStory(notes, sentences).then((d) => { if (this.drawn === told) this.drawing = d; });
  }
  override updated(changed: Map<string, unknown>) {
    if (changed.has('playing') && this.playing !== null) for (const at of ['.line.now', 'li.now']) this.renderRoot.querySelector(at)?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }
  private tell(name: string, detail: unknown = null) { this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true })); }
  private run(command: ModuxCommand) { this.tell('modux-command', { command }); }
  private set(path: (string | number)[], value: unknown) { this.run({ kind: 'set-element-field', type: 'stories', id: this.storyId, path, value } as ModuxCommand); }

  private write = (e: Event) => {
    e.preventDefault();
    const form = e.target as HTMLFormElement, value = (name: string) => (form.elements.namedItem(name) as HTMLInputElement).value;
    const made = sentenceFrom({ who: value('who'), activity: value('does'), what: value('what'), andThen: value('and'), whom: value('whom') }, notesOf(this.store.get('stories', this.storyId)), nextId);
    if (!made) return;
    this.run({ kind: 'add-to-story', id: this.storyId, notes: made.notes, sentences: [made.sentence] });
    form.reset();
    (form.elements.namedItem('who') as HTMLInputElement).focus();
  };
  private bring(text: string, file = '') {
    const read = readEgon(text, nextId), story = this.store.get('stories', this.storyId);
    if (!read) { this.said = t('archi.story.notEgon'); return; }
    // an empty story is the one of the file; one already begun goes on
    const empty = !sentencesOf(story).length, name = file.replace(/(\.(egn|dst|json))+$/i, '').replace(/_\d{4}-\d{2}-\d{2}.*$/, '').trim();
    this.run({ kind: 'add-to-story', id: this.storyId, notes: read.notes, sentences: read.sentences });
    if (empty && name) this.set(['name'], name);
    if (read.description && !story?.description) this.set(['description'], read.description);
    this.said = [t('archi.story.brought', { n: read.sentences.length }), read.left && t('archi.story.leftOut', { n: read.left })].filter(Boolean).join(' ');
  }
  private convert() {
    const story = this.store.get('stories', this.storyId)!, ids = this.chosen.size ? [...this.chosen] : undefined;
    const { done, acts, left } = storyConversions(this.store, story, ids), all = [...done, ...acts];
    if (all.length) {
      this.run({ kind: 'convert-story', id: this.storyId, ...(ids ? { sentenceIds: ids } : {}) });
      // in the same gesture, so that undo takes back both
      if (this.draw) this.tell('sketches-drawn', [...new Map(all.map((d) => [d.elementId, d])).values()]);
    }
    const made = all.filter((d) => d.isNew).length;
    this.said = [made && t('archi.sketch.made', { n: made }), all.length - made && t('archi.sketch.linked', { n: all.length - made }),
      left.length && t('archi.sketch.left', { names: left.map((n) => `«${n}»`).join(', ') })].filter(Boolean).join(' ');
    this.chosen = new Set();
  }

  private node(n: StoryNode, element: string | undefined) {
    const now = this.playing !== null && n.told.includes(this.playing), cx = n.w / 2, shape = n.note.kind;
    const label = n.note.text.length > 19 ? `${n.note.text.slice(0, 18)}…` : n.note.text;
    const go = () => element && this.tell('sketch-element-chosen', element);
    return svg`<g class="node ${element ? 'done' : ''} ${now ? 'now' : ''}" transform="translate(${n.x} ${n.y})" tabindex=${element ? 0 : nothing} role=${element ? 'button' : 'img'} aria-label=${n.note.text}
        @click=${go} @keydown=${(e: KeyboardEvent) => { if (e.key === 'Enter') go(); }}><title>${n.note.text}</title>
      ${shape === 'ACTOR' ? svg`<circle class="shape" cx=${cx} cy="13" r="10"/><path class="shape" d="M${cx - 18} 48 a18 20 0 0 1 36 0 z"/>`
        : shape === 'EXTERNAL_SYSTEM' ? svg`<rect class="shape" x=${cx - 24} y="6" width="48" height="32" rx="3"/><path class="shape" d="M${cx - 12} 46 h24 M${cx} 38 v8"/>`
        : svg`<path class="shape" d="M${cx - 17} 3 h24 l10 10 v35 h-34 z M${cx + 7} 3 v10 h10"/>`}
      <text x=${cx} y="65">${label}</text></g>`;
  }
  private line(l: StoryLine) {
    const now = l.sentence === this.playing;
    return svg`<g class="line ${now ? 'now' : ''}"><path marker-end="url(#to)" d="M${l.points.map((p) => `${p.x} ${p.y}`).join(' L')}"/>
      ${l.label ? svg`<rect x=${l.label.x} y=${l.label.y} width=${l.label.w} height=${l.label.h}/><text x=${l.label.x + l.label.w / 2} y=${l.label.y + 14}>${l.text.length > 42 ? `${l.text.slice(0, 41)}…` : l.text}<title>${l.text}</title></text>` : nothing}</g>`;
  }
  private noteChoice(label: string, value: string | undefined, notes: SketchNote[], set: (id: string) => void, none = false) {
    return html`<select aria-label=${label} title=${label} @change=${(e: Event) => set(target(e).value)}>
      ${none ? html`<option value="" ?selected=${!value}>—</option>` : nothing}${notes.map((n) => html`<option value=${n.id} ?selected=${n.id === value}>${n.text}</option>`)}</select>`;
  }
  /** Who may use what was already there is not touched when it is linked: it is said, and one decides. */
  private mayNot(s: Sentence, notes: SketchNote[]) {
    const roleId = notes.find((n) => n.id === s.actorNoteId)?.elementId, role = roleId ? this.store.get('roles', roleId) : undefined;
    const may = this.store.all('roles').filter((r) => (r.allowedUseCaseIds as string[] | undefined)?.includes(s.elementId!));
    if (!role || !may.length || may.some((r) => r.id === roleId)) return nothing;
    return html`<small>${t('archi.story.mayNot', { name: String(role.name ?? role.id) })} <button @click=${() => this.run({ kind: 'add-actor-use', sourceId: role.id, targetId: s.elementId } as ModuxCommand)}>${t('archi.story.allow')}</button></small>`;
  }
  /** The same act told with other words: nobody guesses it, it is chosen. */
  private alreadyThere(s: Sentence, n: number) {
    const useCases = this.store.all('useCases').map((u) => ({ id: u.id, name: String(u.title || u.name || u.id) })).sort((a, b) => a.name.localeCompare(b.name));
    if (!useCases.length) return nothing;
    return html`<small><select aria-label=${t('archi.story.isAlready', { n })} @change=${(e: Event) => this.set(['sentences', s.id, 'elementId'], target(e).value || undefined)}>
      <option value="" selected>${t('archi.story.newUseCase')}</option>${useCases.map((u) => html`<option value=${u.id}>${u.name}</option>`)}</select></small>`;
  }
  private sentence(s: Sentence, i: number, all: Sentence[], notes: SketchNote[]) {
    const n = i + 1, then = s.then ?? [], useCase = s.elementId ? this.store.get('useCases', s.elementId) : undefined;
    const steps = (next: StoryStep[]) => this.set(['sentences', s.id, 'then'], next.length ? next : undefined);
    const move = (by: -1 | 1) => { const next = [...all]; [next[i], next[i + by]] = [next[i + by], next[i]]; this.set(['sentences'], next); };
    const words = (label: string, value: string | undefined, set: (text: string) => void) => html`<input aria-label=${label} title=${label} .value=${value ?? ''} @change=${(e: Event) => set(target(e).value.trim())} @keydown=${(e: KeyboardEvent) => { if (e.key === 'Enter') target(e).blur(); }} />`;
    return html`<li class="${useCase ? 'done' : ''} ${this.playing === i ? 'now' : ''}"><b>${n}</b>
      ${useCase || isElsewhere(s, notes) ? nothing : html`<input type="checkbox" aria-label=${t('archi.story.choose', { n })} .checked=${this.chosen.has(s.id)} @change=${() => { const next = new Set(this.chosen); if (!next.delete(s.id)) next.add(s.id); this.chosen = next; }} />`}
      ${this.noteChoice(t('archi.story.who'), s.actorNoteId, notes.filter((x) => x.kind === 'ACTOR' || x.kind === 'EXTERNAL_SYSTEM' || x.id === s.actorNoteId), (id) => this.set(['sentences', s.id, 'actorNoteId'], id))}
      ${words(t('archi.story.does'), s.activity, (text) => { if (text) this.set(['sentences', s.id, 'activity'], text); else this.requestUpdate(); })}
      ${this.noteChoice(t('archi.story.what'), s.objectNoteId, notes, (id) => this.set(['sentences', s.id, 'objectNoteId'], id || undefined), true)}
      ${then.map((x, at) => html`${words(t('archi.story.and'), x.activity, (text) => steps(then.map((y, k) => { if (k !== at) return y; const { activity: _, ...rest } = y; return text ? { ...rest, activity: text } : rest; })))}
        ${this.noteChoice(t('archi.story.whom'), x.noteId, notes, (id) => steps(then.map((y, k) => (k === at ? { ...y, noteId: id } : y))))}<button title=${t('archi.story.lessThen', { n })} @click=${() => steps(then.filter((_, k) => k !== at))}>−</button>`)}
      <button title=${t('archi.story.moreThen', { n })} @click=${() => steps([...then, { noteId: notes[0].id }])}>+</button><span class="grow"></span>
      <button title=${t('archi.story.before', { n })} ?disabled=${!i} @click=${() => move(-1)}>↑</button><button title=${t('archi.story.after', { n })} ?disabled=${i === all.length - 1} @click=${() => move(1)}>↓</button>
      <button title=${t('archi.story.remove', { n })} @click=${() => this.run({ kind: 'remove-piece', type: 'stories', id: this.storyId, list: 'sentences', pieceId: s.id })}>✕</button>
      ${useCase ? html`<small>✓ <button @click=${() => this.tell('sketch-element-chosen', s.elementId)}>${useCase.title || useCase.name || useCase.id}</button></small>${this.mayNot(s, notes)}` : isElsewhere(s, notes) ? html`<small>${t('archi.story.elsewhere')}</small>` : this.alreadyThere(s, n)}</li>`;
  }
  private who(n: SketchNote, sentences: Sentence[], element: string | undefined) {
    const used = sentences.some((s) => s.actorNoteId === n.id || s.objectNoteId === n.id || s.then?.some((x) => x.noteId === n.id));
    const name = element && key(element) !== key(n.text) ? element : n.text;
    return html`<span class="who ${element ? 'done' : ''}">${element ? html`✓ <button @click=${() => this.tell('sketch-element-chosen', n.elementId)}>${name}</button>` : html`
      <input aria-label=${t('archi.sketch.text', { name })} .value=${n.text} @change=${(e: Event) => { const text = target(e).value.trim(); if (text) this.set(['notes', n.id, 'text'], text); else target(e).value = n.text; }} />
      <select aria-label=${t('archi.sketch.kindOf', { name })} @change=${(e: Event) => this.set(['notes', n.id, 'kind'], target(e).value)}>${STORY_KINDS.map((k) => html`<option value=${k} ?selected=${k === n.kind}>${t(`archi.sketch.${k}`)}</option>`)}</select>`}
      ${used ? nothing : html`<button title=${t('archi.sketch.remove', { name })} @click=${() => this.run({ kind: 'remove-piece', type: 'stories', id: this.storyId, list: 'notes', pieceId: n.id })}>✕</button>`}</span>`;
  }

  override render() {
    const story = this.store.get('stories', this.storyId);
    if (!story) return nothing;
    const notes = notesOf(story), sentences = sentencesOf(story), at = this.playing;
    const elements = new Map(this.store.types().flatMap((type) => this.store.all(type).map((e) => [e.id, String(e.title || e.name || e.id)] as const)));
    const alive = (n: SketchNote) => (n.elementId && elements.has(n.elementId) ? n.elementId : undefined);
    const would = storyConversions(this.store, story, this.chosen.size ? [...this.chosen] : undefined), n = would.done.length + would.acts.length;
    // while it is played, what has not been told yet is not there
    const shown = (told: number[]) => at === null || told.some((x) => x <= at);
    return html`<div class="box" role="region" aria-label=${t('archi.story.board')} @keydown=${(e: Event) => e.stopPropagation()}>
      <header><input class="title" aria-label=${t('archi.props.name')} .value=${String(story.name ?? '')} @keydown=${(e: KeyboardEvent) => { if (e.key === 'Enter') target(e).blur(); }}
          @change=${(e: Event) => this.set(['name'], target(e).value.trim() || undefined)} />
        <label>${t('archi.sketch.context')} <select aria-label=${t('archi.sketch.context')} title=${t('archi.sketch.contextHint')}
          @change=${(e: Event) => this.run({ kind: 'set-sketches-context', id: this.storyId, boundedContextId: target(e).value || undefined })}>
          <option value="" ?selected=${!story.boundedContextId}>${t('archi.sketch.noContext')}</option>
          ${this.store.all('boundedContexts').map((c) => html`<option value=${c.id} ?selected=${c.id === story.boundedContextId}>${c.name ?? c.id}</option>`)}</select></label>
        <button class="main" ?disabled=${!n} @click=${() => this.convert()}>${t(this.chosen.size ? 'archi.sketch.convertChosen' : 'archi.sketch.convertAll', { n })}</button>
        <label><input type="checkbox" .checked=${this.draw} @change=${(e: Event) => (this.draw = target(e).checked)} /> ${t('archi.sketch.draw')}</label>
        ${at === null ? html`<button ?disabled=${!sentences.length} @click=${() => (this.playing = 0)}>▶ ${t('archi.story.play')}</button>` : html`
          <button aria-label=${t('archi.walk.previous')} ?disabled=${!at} @click=${() => (this.playing = at - 1)}>‹</button><span aria-live="polite">${t('archi.walk.progress', { n: at + 1, total: sentences.length })}</span>
          <button aria-label=${t('archi.walk.next')} ?disabled=${at === sentences.length - 1} @click=${() => (this.playing = at + 1)}>›</button><button @click=${() => (this.playing = null)}>${t('archi.story.stop')}</button>`}
        <span class="soft" role="status">${this.said}</span><span class="grow"></span>
        <input hidden type="file" accept=".egn,.dst,.json" @change=${async (e: Event) => { const input = target(e), file = input.files?.[0]; input.value = ''; if (file) this.bring(await file.text(), file.name); }} />
        <button title=${t('archi.story.importHint')} @click=${() => this.renderRoot.querySelector<HTMLInputElement>('input[type=file]')!.click()}>${t('archi.story.import')}</button>
        <button @click=${() => this.tell('workshop-closed')}>${t('archi.changes.close')}</button></header>
      ${sentences.length ? html`<div class="told"><div class="drawing" tabindex="0" role="group" aria-label=${t('archi.story.drawing')}><svg width=${this.drawing.w} height=${this.drawing.h}>
          <defs><marker id="to" viewBox="0 0 8 8" refX="7" refY="4" markerWidth="8" markerHeight="8" markerUnits="userSpaceOnUse" orient="auto"><path d="M0 0 L8 4 L0 8 z" fill="#475569"/></marker></defs>
          ${this.drawing.lines.filter((l) => shown([l.sentence])).map((l) => this.line(l))}${this.drawing.nodes.filter((x) => shown(x.told)).map((x) => this.node(x, alive(notes.find((y) => y.id === x.note.id) ?? x.note)))}</svg></div>
        <ol>${sentences.map((s, i) => (shown([i]) ? this.sentence(s, i, sentences, notes) : nothing))}</ol></div>
        <div class="cast" role="group" aria-label=${t('archi.story.cast')}>${notes.map((x) => this.who(x, sentences, alive(x) && elements.get(x.elementId!)))}</div>`
        : html`<p class="soft grow">${t('archi.story.empty')}</p>`}
      <form class="write" @submit=${this.write} @paste=${(e: ClipboardEvent) => { const text = e.clipboardData?.getData('text') ?? ''; if (/^\s*[[{]/.test(text)) { e.preventDefault(); this.bring(text); } }}>
        <datalist id="notes">${notes.map((x) => html`<option value=${x.text}></option>`)}</datalist>
        ${(['who', 'does', 'what', 'and', 'whom'] as const).map((name) => html`<input name=${name} aria-label=${t(`archi.story.${name}`)} placeholder=${t(`archi.story.${name}Hint`)} list=${name === 'does' || name === 'and' ? nothing : 'notes'} autocomplete="off" />`)}
        <button>${t('archi.story.add')}</button></form>
    </div>`;
  }
}
