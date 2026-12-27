/** One type against another, next to the canvas: what is related, and the rows and columns with nothing. Only to be read. */
import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t } from '../i18n/index.js';
import { matrix, type MatrixItem } from '../store/matrix.js';
import { ROOT_TYPES, rootDef } from '../store/schema.js';
import type { ModelStore } from '../store/store.js';
import { typeLabel } from './all-fields.js';

const FIRST: [string, string][] = [['requirements', 'useCases'], ['useCases', 'domainEvents']];

@customElement('modux-matrix')
export class ModuxMatrix extends LitElement {
  static override styles = css`
    :host { position: fixed; left: 0; right: 0; bottom: 0; z-index: 55; font: 13px ui-sans-serif, system-ui; color: #0f172a; }
    .box { background: #fff; border-top: 2px solid #94a3b8; max-height: 60vh; display: flex; flex-direction: column; padding: 8px 16px 12px; box-shadow: 0 -8px 24px #0f172a22; }
    header { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding-bottom: 8px; } h3 { margin: 0; font-size: 14px; } .soft { color: #64748b; flex: 1; }
    .scroll { overflow: auto; } table { border-collapse: separate; border-spacing: 0; }
    th, td { border-right: 1px solid #e2e8f0; border-bottom: 1px solid #e2e8f0; padding: 0; background: #fff; }
    thead th { position: sticky; top: 0; z-index: 1; vertical-align: bottom; } tbody th { position: sticky; left: 0; text-align: left; max-width: 280px; }
    thead th:first-child { left: 0; z-index: 2; }
    thead button { writing-mode: vertical-rl; transform: rotate(180deg); max-height: 170px; } td { text-align: center; min-width: 26px; }
    .none { background: #fef3c7; } .none button { color: #92400e; font-weight: 600; }
    button, select { font: inherit; } header button, select { padding: 3px 10px; border: 1px solid #94a3b8; border-radius: 4px; background: #f8fafc; cursor: pointer; }
    table button { border: 0; background: none; padding: 4px 8px; cursor: pointer; color: inherit; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 100%; }
    td button { color: #1d4ed8; width: 100%; } table button:hover { text-decoration: underline; }`;
  @property({ attribute: false }) store!: ModelStore;
  /** Changes with the model: the store is always the same one. */
  @property({ attribute: false }) version: unknown;
  @state() private row = '';
  @state() private column = '';
  protected language = new LanguageController(this);

  private tell(name: string, detail: unknown = null) { this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true })); }
  private pick(label: string, value: string, types: string[], set: (type: string) => void) {
    return html`<select aria-label=${label} @change=${(e: Event) => set((e.target as HTMLSelectElement).value)}>
      ${types.map((x) => html`<option value=${x} ?selected=${x === value}>${typeLabel(rootDef(x)!)} (${this.store.all(x).length})</option>`)}</select>`;
  }
  private name(x: MatrixItem, none: boolean) {
    return html`<th class=${none ? 'none' : ''}><button title=${none ? `${x.name}: ${t('archi.matrix.nothing')}` : x.name} @click=${() => this.tell('matrix-chosen', x.id)}>${x.name}</button></th>`;
  }
  override render() {
    const types = ROOT_TYPES.filter((x) => this.store.all(x).length);
    const start = FIRST.find((pair) => pair.every((x) => types.includes(x))) ?? [types[0], types[1] ?? types[0]];
    const row = types.includes(this.row) ? this.row : start[0], column = types.includes(this.column) ? this.column : start[1];
    const close = html`<button @click=${() => this.tell('matrix-closed')}>${t('archi.changes.close')}</button>`;
    if (!types.length) return html`<div class="box" role="region" aria-label=${t('archi.matrix.title')}><header><h3>${t('archi.matrix.title')}</h3><span class="soft">${t('archi.matrix.empty')}</span>${close}</header></div>`;
    const { rows, columns, marks } = matrix(this.store, row, column);
    const used = new Set([...marks.values()].flatMap((m) => [...m.keys()]));
    const alone = { rows: rows.filter((r) => !marks.has(r.id)).length, columns: columns.filter((c) => !used.has(c.id)).length };
    return html`<div class="box" role="region" aria-label=${t('archi.matrix.title')}>
      <header><h3>${t('archi.matrix.title')}</h3>
        ${this.pick(t('archi.matrix.rows'), row, types, (x) => { this.row = x; this.column = column; })} ×
        ${this.pick(t('archi.matrix.columns'), column, types, (x) => { this.column = x; this.row = row; })}
        <span class="soft">${alone.rows || alone.columns ? t('archi.matrix.alone', { rows: String(alone.rows), columns: String(alone.columns) }) : t('archi.matrix.complete')}</span>${close}</header>
      <div class="scroll"><table>
        <thead><tr><th></th>${columns.map((c) => this.name(c, !used.has(c.id)))}</tr></thead>
        <tbody>${rows.map((r) => html`<tr>${this.name(r, !marks.has(r.id))}${columns.map((c) => {
          const by = marks.get(r.id)?.get(c.id);
          return html`<td>${by ? html`<button title=${`${r.name} × ${c.name}`} aria-label=${`${r.name} × ${c.name}`} @click=${() => this.tell('matrix-chosen', by)}>●</button>` : nothing}</td>`;
        })}</tr>`)}</tbody></table></div></div>`;
  }
}
