/**
 * Every field of an element, drawn from the schema of the model: what the specific panels leave
 * out is edited here, nested pieces included, and references are chosen by name.
 */
import { LitElement, css, html, nothing, type PropertyValues, type TemplateResult } from 'lit';
import { property, state } from 'lit/decorators.js';
import type { ModuxCommand } from '../commands.js';
import { t } from '../i18n/index.js';
import { fieldName, typeName } from '../i18n/model-names.js';
import {
  ROOT_TYPES, candidates, everything, fieldsOf, locate, rootDef, targetsOf, typeDoc, valueAt,
  type DefName, type Field, type Located, type Path,
} from '../store/schema.js';
import { isPresent, type ModelStore } from '../store/store.js';

import { aggregateShape } from './aggregate-shape.js';

type Piece = Record<string, unknown>;

/** `readModelId` → `Read model`: the name the model itself uses, for what is stored. */
export function rawLabel(name: string): string {
  const words = name.replace(/Id(s?)$/, '$1').replace(/([a-z0-9])([A-Z])/g, '$1 $2').toLowerCase();
  return words[0].toUpperCase() + words.slice(1);
}
export const rawType = (def: DefName): string => rawLabel(def.replace(/Entity$/, '').replace(/^./, (c) => c.toLowerCase()));
/** The same, as it is called on the screen. */
export const fieldLabel = (name: string): string => fieldName(rawLabel(name));
/** `ModelFieldEntity` → `Model field`, or what it is called in the language of the screen. */
export const typeLabel = (def: DefName): string => typeName(rawType(def));

/** The value of an enumeration is called in the code by its id, so there it is what the person writes. */
const VALUE = 'EnumValueEntity';
const constant = (name: string) => name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^A-Za-z0-9]+/g, '_').replace(/^_+|_+$/g, '').toUpperCase();

const lines = (text: string) => text.split('\n').map((x) => x.trim()).filter(Boolean);
const target = (e: Event) => e.target as HTMLInputElement;

export class AllFields extends LitElement {
  @property({ attribute: false }) store: ModelStore | null = null;
  /** The store changes in place: a new model says it did. */
  @property({ attribute: false }) model: unknown = null;
  @property() elementId = '';
  @state() private query = '';
  @state() private onlyFilled = false;
  /** The pieces unfolded, and the new items nothing has been written in yet, by path. */
  @state() private open = new Set<string>();
  @state() private drafts = new Set<string>();
  private all: Located[] = [];

  override willUpdate(changed: PropertyValues<this>) {
    if (changed.has('elementId')) { this.open = new Set(); this.drafts = new Set(); this.query = ''; }
    if ((changed.has('store') || changed.has('model')) && this.store) this.all = [...everything(this.store)];
    if (changed.has('model') && this.drafts.size) this.drafts = this.pending();
  }

  /** The drafts still waiting: something written in one makes it an item like the others. */
  private pending(): Set<string> {
    const at = this.store && locate(this.store, this.elementId);
    if (!at) return new Set();
    const element = this.store!.get(at.type, at.rootId);
    return new Set([...this.drafts].filter((key) => {
      const path = key.split('/').map((x) => (/^\d+$/.test(x) ? Number(x) : x)), i = path.pop() as number;
      return ((valueAt(element, [...at.path, ...path]) as unknown[] | undefined)?.length ?? 0) === i;
    }));
  }

  private run(...commands: ModuxCommand[]) {
    // one gesture is one step to undo
    for (const command of commands)
      this.dispatchEvent(new CustomEvent('modux-command', { detail: { command }, bubbles: true, composed: true }));
  }
  private go(to: Located) {
    this.dispatchEvent(new CustomEvent('element-chosen', { detail: { id: to.rootId }, bubbles: true, composed: true }));
  }

  private relationships(def: DefName, value: Piece) {
    if (!this.store || !['AggregateEntity', 'UseCaseEntity'].includes(def)) return nothing;
    const model = def === 'AggregateEntity' ? value.modelId : value.inputModelId;
    if (typeof model !== 'string') return nothing;
    const { rows, truncated } = aggregateShape(this.store, model);
    if (!rows.length && !truncated) return nothing;
    const link = (row: typeof rows[number]) => {
      const match = locate(this.store!, row.target);
      return match && match.type === row.bucket && !match.path.length
        ? html`<button @click=${() => this.go(match)}>${row.label}</button>`
        : row.label;
    };
    return html`<details class="shape">
      <summary>${t('archi.shape.title')} (${rows.length}${truncated ? '+' : ''})</summary>
      ${rows.map(row => html`<div>
        <code>${row.path}</code>
        <span>${t(`archi.shape.${row.kind}`)} ·
          ${link(row)}
          ${row.age != null ? t('archi.shape.age', { seconds: String(row.age) }) : nothing}
        </span>
        ${row.warning ? html`<strong>${t(`archi.shape.${row.warning}`)}</strong>` : nothing}
      </div>`)}
      ${truncated ? html`<strong>${t('archi.shape.truncated')}</strong>` : nothing}
    </details>`;
  }

  override render() {
    const at = this.store && locate(this.store, this.elementId);
    if (!at) return nothing;
    const value = valueAt(this.store!.get(at.type, at.rootId), at.path) as Piece;
    const set = (path: Path, v: unknown): ModuxCommand =>
      ({ kind: 'set-element-field', type: at.type, id: at.rootId, path: [...at.path, ...path], value: v });
    return html`
      <div class="head">
        <b>${typeLabel(at.def)}</b><code>${at.id}</code>${at.owner ? html`<span>${t('archi.all.inside', { owner: at.owner })}</span>` : nothing}
        ${at.path.length ? nothing : html`<button class="delete" @click=${() => this.run({ kind: 'remove-element', type: at.type, id: at.id })}>${t('archi.all.delete')}</button>`}
      </div>
      ${!at.path.length && typeDoc(at.type) ? html`<p>${typeDoc(at.type)}</p>` : nothing}
      ${this.relationships(at.def, value)}
      <div class="find">
        <input type="search" placeholder=${t('archi.all.search')} .value=${this.query} @keydown=${this.keys} @input=${(e: Event) => (this.query = target(e).value)} />
        <label><input type="checkbox" .checked=${this.onlyFilled} @change=${(e: Event) => (this.onlyFilled = target(e).checked)} /> ${t('archi.all.onlyFilled')}</label>
      </div>
      ${this.piece(at.def, value, [], (path, v) => this.run(set(path, v)), at, set)}`;
  }

  private piece(def: DefName, value: Piece | undefined, path: Path, save: (path: Path, v: unknown) => void, at: Located, set: (path: Path, v: unknown) => ModuxCommand): TemplateResult {
    const q = path.length ? '' : this.query.trim().toLowerCase();
    const fields = fieldsOf(def).filter((f) => (f.name !== 'id' || def === VALUE)
      && (!q || f.name.toLowerCase().includes(q) || fieldLabel(f.name).toLowerCase().includes(q))
      && (!this.onlyFilled || isPresent(value?.[f.name])));
    return html`<div class="fields">${fields.map((f) => this.field(f, def, value?.[f.name], [...path, f.name], save, at, set))}
      ${fields.length ? nothing : html`<div class="none">${t('archi.all.noFields')}</div>`}</div>`;
  }

  private field(f: Field, def: DefName, value: unknown, path: Path, save: (path: Path, v: unknown) => void, at: Located, set: (path: Path, v: unknown) => ModuxCommand): TemplateResult {
    const to = (v: unknown) => save(path, v);
    const key = path.join('/');
    const wide = (body: unknown) => html`<div class="wide" data-field=${key}>${body}</div>`;
    const row = (body: unknown) => html`<label class=${isPresent(value) ? 'filled' : ''} title=${f.doc ?? f.name}>${fieldLabel(f.name)}</label><div data-field=${key}>${body}</div>`;
    switch (f.kind) {
      case 'text': return row(this.text(f, value as string | undefined, to));
      case 'bool': return row(html`<input type="checkbox" .checked=${value === true} @change=${(e: Event) => to(target(e).checked)} />`);
      case 'int': case 'number': return row(html`<input type="number" step=${f.kind === 'int' ? '1' : 'any'} .value=${value === undefined ? '' : String(value)} @keydown=${this.keys}
        @change=${(e: Event) => { const el = target(e); if (el.validity.valid) to(el.value === '' ? undefined : el.valueAsNumber); }} />`);
      case 'enum': return row(html`<select @change=${(e: Event) => to(target(e).value || undefined)}>
        <option value="" ?selected=${!value}></option>
        ${f.values!.map((v) => html`<option value=${v} ?selected=${v === value}>${v}</option>`)}</select>`);
      case 'ref': return row(this.reference(f, def, value as string | undefined, path, at, set));
      case 'refs': return row(this.references(f, def, (value as string[] | undefined) ?? [], path, at, set));
      case 'texts': return row(this.area(((value as string[] | undefined) ?? []).join('\n'), t('archi.all.onePerLine'), (v) => to(lines(v))));
      case 'grid': return row(this.area(((value as string[][] | undefined) ?? []).map((r) => r.join(' | ')).join('\n'), t('archi.all.gridHint'), (v) => to(lines(v).map((l) => l.split('|').map((x) => x.trim())))));
      case 'map': return row(this.area(Object.entries((value as Record<string, string> | undefined) ?? {}).map(([k, v]) => `${k}=${v}`).join('\n'), t('archi.all.mapHint'),
        (v) => to(Object.fromEntries(lines(v).filter((l) => l.indexOf('=') > 0).map((l) => [l.slice(0, l.indexOf('=')).trim(), l.slice(l.indexOf('=') + 1).trim()])))));
      case 'object': return wide(this.fold(key, html`<span class=${isPresent(value) ? 'filled' : ''} title=${f.doc ?? f.name}>${fieldLabel(f.name)}</span>`, nothing,
        () => this.piece(f.of!, value as Piece | undefined, path, save, at, set)));
      case 'list': return wide(this.list(f, (value as Piece[] | undefined) ?? [], path, save, at, set));
    }
  }

  private text(f: Field, value: string | undefined, to: (v: unknown) => void) {
    const change = (e: Event) => to(target(e).value || undefined);
    if (f.examples) return html`<select @change=${change}>
      ${['', ...(value && !f.examples.includes(value) ? [value] : []), ...f.examples].map((v) => html`<option value=${v} ?selected=${v === (value ?? '')}>${v}</option>`)}</select>`;
    // what already has several lines, or is prose, is not squeezed into one
    return value?.includes('\n') || /description|intent|text|prompt|notes|content$/i.test(f.name)
      ? this.area(value ?? '', '', (v) => to(v || undefined))
      : html`<input .value=${value ?? ''} @keydown=${this.keys} @change=${change} />`;
  }
  private area(value: string, placeholder: string, to: (v: string) => void) {
    return html`<textarea rows=${Math.min(8, Math.max(2, value.split('\n').length))} placeholder=${placeholder} .value=${value} @keydown=${(e: Event) => e.stopPropagation()}
      @change=${(e: Event) => to(target(e).value)}></textarea>`;
  }
  /** Enter saves a field, and nothing typed reaches the shortcuts of the canvas. */
  private keys = (e: KeyboardEvent) => { e.stopPropagation(); if (e.key === 'Enter') target(e).blur(); };

  // ---- references ------------------------------------------------------------
  private choices(f: Field, def: DefName, at: Located) {
    const found = candidates(this.all, f.name, def, at.rootId);
    const targets = targetsOf(f.name, def);
    const type = targets.length === 1 ? ROOT_TYPES.find((x) => rootDef(x) === targets[0]) : undefined;
    // the owner tells apart what is called the same
    const text = (c: Located) => `${c.name}${c.owner ? ` · ${c.owner}` : ''}${targets.length === 1 ? '' : ` (${typeLabel(c.def)})`}`;
    return { found, type, text, create: type ? html`<option value=" new">${t('archi.all.createNew', { type: typeLabel(targets[0]) })}</option>` : nothing };
  }
  /** A new element for a reference to point at. */
  private created(type: string, at: Located, f: Field): { id: string; command: ModuxCommand } {
    const id = `${rawLabel(f.name).toLowerCase().replace(/ /g, '-').replace(/s$/, '')}-${Date.now()}`;
    return { id, command: { kind: 'add-element', type, id, name: `${at.name}${rawLabel(f.name).replace(/ (.)/g, (_, c: string) => c.toUpperCase()).replace(/s$/, '')}` } };
  }
  private reference(f: Field, def: DefName, value: string | undefined, path: Path, at: Located, set: (path: Path, v: unknown) => ModuxCommand) {
    const { found, type, text, create } = this.choices(f, def, at);
    const now = found.find((c) => c.id === value) ?? this.all.find((c) => c.id === value);
    const change = (e: Event) => {
      const v = target(e).value;
      if (v !== ' new') { this.run(set(path, v || undefined)); return; }
      const made = this.created(type!, at, f);
      this.run(made.command, set(path, made.id));
    };
    return html`<span class="ref"><select @change=${change}>
        <option value="" ?selected=${!value}></option>${create}
        ${value && !found.includes(now!) ? html`<option value=${value} selected>${now ? text(now) : t('archi.all.missing', { id: value })}</option>` : nothing}
        ${found.map((c) => html`<option value=${c.id} ?selected=${c.id === value}>${text(c)}</option>`)}</select>
      ${now ? html`<button title=${t('archi.all.goTo')} @click=${() => this.go(now)}>→</button>` : nothing}</span>`;
  }
  private references(f: Field, def: DefName, ids: string[], path: Path, at: Located, set: (path: Path, v: unknown) => ModuxCommand) {
    const { found, type, text, create } = this.choices(f, def, at);
    const add = (e: Event) => {
      const v = target(e).value;
      target(e).value = '';
      if (!v) return;
      const made = v === ' new' ? this.created(type!, at, f) : null;
      this.run(...(made ? [made.command] : []), set(path, [...ids, made?.id ?? v]));
    };
    return html`<div class="chips">${ids.map((id, i) => {
        const now = found.find((c) => c.id === id) ?? this.all.find((c) => c.id === id);
        return html`<span class="chip" data-id=${id}><a @click=${() => now && this.go(now)}>${now ? text(now) : t('archi.all.missing', { id })}</a>
          <button title=${t('archi.all.remove')} @click=${() => this.run(set(path, ids.filter((_, j) => j !== i)))}>✕</button></span>`;
      })}</div>
      <select @change=${add}><option value="">${t('archi.all.add')}</option>${create}
        ${found.filter((c) => !ids.includes(c.id)).map((c) => html`<option value=${c.id}>${text(c)}</option>`)}</select>`;
  }

  // ---- nested pieces ---------------------------------------------------------
  private toggle(key: string) {
    const open = new Set(this.open);
    if (!open.delete(key)) open.add(key);
    this.open = open;
  }
  private fold(key: string, title: unknown, tools: unknown, body: () => unknown) {
    const open = this.open.has(key);
    return html`<div class="fold" data-piece=${key}><div class="bar"><button class="twist" aria-expanded=${open} @click=${() => this.toggle(key)}>${open ? '▾' : '▸'} ${title}</button>${tools}</div>
      ${open ? html`<div class="inner">${body()}</div>` : nothing}</div>`;
  }
  private list(f: Field, items: Piece[], path: Path, save: (path: Path, v: unknown) => void, at: Located, set: (path: Path, v: unknown) => ModuxCommand) {
    const key = path.join('/');
    const hasId = fieldsOf(f.of!).some((x) => x.name === 'id');
    const stepOf = (item: Piece, i: number): string | number => (typeof item.id === 'string' ? item.id : i);
    const add = () => {
      // what has no id is nothing until something is written in it: it waits here
      const id = f.of === VALUE ? `VALUE_${items.length + 1}` : `${rawType(f.of!).toLowerCase().replace(/ /g, '-')}-${Date.now()}`;
      this.open = new Set([...this.open, `${key}/${hasId ? id : items.length}`]);
      if (hasId) save(path, [...items, { id }]);
      else this.drafts = new Set([...this.drafts, `${key}/${items.length}`]);
    };
    const move = (i: number, by: number) => {
      const next = [...items];
      next.splice(i + by, 0, ...next.splice(i, 1));
      save(path, next);
    };
    /** The id of a value goes after its name until it is given one of its own. */
    const saveValue = (i: number) => (p: Path, v: unknown) => {
      const item = items[i], next = { ...item, [p.at(-1)!]: v };
      if (p.at(-1) === 'name' && (/^VALUE_\d+$/.test(String(item.id)) || item.id === constant(String(item.name ?? '')))) next.id = constant(String(v ?? '')) || item.id;
      if (!next.id || items.some((x, j) => j !== i && x.id === next.id)) return this.requestUpdate(); // two with the same id
      this.open = new Set([...this.open, `${key}/${String(next.id)}`]);
      save(path, items.map((x, j) => (j === i ? next : x)));
    };
    const draft = this.drafts.has(`${key}/${items.length}`);
    return html`<div class="bar list"><span class=${items.length ? 'filled' : ''} title=${f.doc ?? f.name}>${fieldLabel(f.name)}${items.length ? ` (${items.length})` : ''}</span>
        <button class="more" @click=${add} ?disabled=${draft}>+ ${typeLabel(f.of!)}</button></div>
      ${[...items, ...(draft ? [{} as Piece] : [])].map((item, i) => {
        const step = stepOf(item, i), isDraft = i === items.length;
        return this.fold(`${key}/${step}`, this.summary(f.of!, item, i), isDraft ? nothing : html`<span class="tools">
            <button title=${t('archi.all.up')} ?disabled=${i === 0} @click=${() => move(i, -1)}>↑</button>
            <button title=${t('archi.all.down')} ?disabled=${i === items.length - 1} @click=${() => move(i, 1)}>↓</button>
            <button title=${t('archi.all.remove')} @click=${() => save(path, items.filter((_, j) => j !== i))}>✕</button></span>`,
          () => this.piece(f.of!, item, [...path, step], f.of === VALUE ? saveValue(i) : save, at, set));
      })}`;
  }
  /** What to call an item: its name or, without one, the first things it says. */
  private summary(def: DefName, item: Piece, i: number): string {
    const said = fieldsOf(def).filter((f) => f.name !== 'id').map((f) => ({ f, v: item[f.name] })).filter(({ v }) => typeof v === 'string' || typeof v === 'number');
    const say = ({ f, v }: { f: Field; v: unknown }) => (f.kind === 'ref' ? this.all.find((c) => c.id === v)?.name ?? String(v) : String(v));
    const text = said.slice(0, 2).map(say).join(' · ');
    return text ? (text.length > 60 ? `${text.slice(0, 60)}…` : text) : `${typeLabel(def)} ${i + 1}`;
  }

  static override styles = css`
    :host { display: block; padding: 10px 14px; font-size: 13px; color: #1e293b; max-width: 720px; }
    .shape { margin: 10px 0; border-block: 1px solid #e2e8f0; padding: 8px 0; }
    .shape summary { cursor: pointer; font-weight: 600; }
    .shape div { margin: 8px 0 0 4px; padding-left: 9px; border-left: 2px solid #93c5fd; overflow-wrap: anywhere; }
    .shape span, .shape strong { display: block; font-size: 12px; }
    .shape strong { color: #92400e; }
    .shape button { border: none; background: none; text-decoration: underline; padding: 1px; color: #1d4ed8; overflow-wrap: anywhere; max-width: 100%; }
    .head { display: flex; gap: 8px; align-items: baseline; } .head code, .head span, p { color: #64748b; font-size: 12px; }
    .head .delete { margin-left: auto; color: #b91c1c; }
    p { margin: 4px 0 0; }
    .find { display: flex; gap: 10px; align-items: center; margin: 8px 0 10px; } .find input[type=search] { flex: 1; min-width: 0; } .find label { white-space: nowrap; color: #64748b; font-size: 12px; }
    .fields { display: grid; grid-template-columns: minmax(90px, 32%) minmax(0, 1fr); gap: 7px 12px; align-items: start; }
    .fields > label { color: #94a3b8; font-size: 12px; padding-top: 5px; overflow-wrap: anywhere; } .filled, .fields > label.filled { color: #1e293b; }
    .wide, .none { grid-column: 1 / -1; } .none { color: #94a3b8; font-size: 12px; }
    input:not([type=checkbox]), select, textarea { font: inherit; box-sizing: border-box; width: 100%; border: 1px solid #cbd5e1; border-radius: 6px; padding: 4px 7px; background: #fff; color: inherit; }
    textarea { resize: vertical; display: block; }
    button { font: inherit; font-size: 12px; border: 1px solid #cbd5e1; background: #fff; border-radius: 5px; padding: 1px 7px; cursor: pointer; color: #475569; } button:disabled { opacity: .4; cursor: default; }
    .ref { display: flex; gap: 6px; } .ref select { flex: 1; min-width: 0; }
    .chips { display: flex; flex-wrap: wrap; gap: 4px; } .chips:not(:empty) { margin-bottom: 5px; }
    .chip { background: #eff6ff; border: 1px solid #bfdbfe; border-radius: 6px; padding: 1px 2px 1px 7px; } .chip a { cursor: pointer; } .chip button { border: 0; background: none; padding: 0 4px; }
    .bar { display: flex; justify-content: space-between; align-items: center; gap: 8px; } .bar.list { color: #94a3b8; font-size: 12px; border-top: 1px solid #e2e8f0; padding-top: 7px; margin-bottom: 3px; }
    .twist { border: 0; background: none; padding: 2px 0; text-align: left; font-size: 13px; color: #1e293b; flex: 1; } .twist span:not(.filled) { color: #94a3b8; font-size: 12px; }
    .more { color: #2563eb; border-style: dashed; } .tools { display: flex; gap: 3px; }
    .inner { border-left: 2px solid #e2e8f0; margin: 3px 0 8px 5px; padding-left: 11px; }
  `;
}
customElements.define('modux-all-fields', AllFields);
