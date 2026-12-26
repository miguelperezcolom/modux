/** One type against another, next to the canvas: what is related, and the rows and columns with nothing. Only to be read. */
import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { LanguageController, t } from '../i18n/index.js';
import { matrix, type How, type Matrix, type MatrixItem } from '../store/matrix.js';
import { ROOT_TYPES, rootDef } from '../store/schema.js';
import type { ModelStore } from '../store/store.js';
import { typeLabel } from './all-fields.js';

/** A full mark is said in the model; a hollow one is a scenario nobody has run here. */
const GLYPH: Record<How, string> = { said: '●', drawn: '◆', scenario: '○' };
const WAYS: How[] = ['said', 'drawn', 'scenario'];
const FIRST: [string, string][] = [['requirements', 'useCases'], ['useCases', 'domainEvents']];

type Axis = 'rows' | 'columns';
const limit = { rows: 40, columns: 32 };
const initial = () => ({ query: '', gaps: false, page: 0 });
const plain = (s: string) => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

@customElement('modux-matrix')
export class ModuxMatrix extends LitElement {
  static override styles = css`
    :host { position: fixed; left: 0; right: 0; bottom: 0; z-index: 55; font: 13px ui-sans-serif, system-ui; color: #0f172a; }
    .box { background: #fff; border-top: 2px solid #94a3b8; max-height: 60vh; display: flex; flex-direction: column; padding: 8px 16px 12px; box-shadow: 0 -8px 24px #0f172a22; }
    header { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding-bottom: 8px; } h3 { margin: 0; font-size: 14px; } .soft { color: #475569; flex: 1; } .key { display: flex; gap: 14px; flex-wrap: wrap; color: #475569; font-size: 12px; padding-bottom: 6px; } .key b { color: #1d4ed8; font-weight: 400; }
    header button, header select { font: inherit; border: 1px solid #94a3b8; background: #fff; border-radius: 6px; padding: 4px 10px; color: #1e293b; } button { cursor: pointer; } :focus-visible { outline: 2px solid #2563eb; outline-offset: 1px; }
    .filters { display: flex; flex-wrap: wrap; gap: 6px 16px; padding-bottom: 8px; }
    .axis { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
    .axis input[type=search] { width: 150px; padding: 4px; border: 1px solid #94a3b8; border-radius: 4px; }
    .axis button { background: #eff6ff; border: 1px solid #bfdbfe; border-radius: 4px; padding: 2px 8px; }
    .axis button:enabled { color: #1d4ed8; cursor: pointer; }
    .range { min-width: 90px; text-align: center; font-variant-numeric: tabular-nums; }
    .box { overflow: auto; }
    .scroll { overflow: auto; min-height: 100px; } table { border-collapse: separate; border-spacing: 0; }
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
  @state() private filters = { rows: initial(), columns: initial() };
  @state() private pairs = false;
  private cached?: { store: ModelStore; version: unknown; row: string; column: string; value: Matrix & { used: Set<string> } };

  // Filtering and paging must never rebuild the entire model reference graph.
  private current(row: string, column: string) {
    const { store, version, cached } = this;
    if (cached && cached.store === store && cached.version === version &&
        cached.row === row && cached.column === column) return cached.value;
    const graph = matrix(store, row, column);
    const used = new Set<string>();
    for (const links of graph.marks.values()) for (const id of links.keys()) used.add(id);
    const value = { ...graph, used };
    this.cached = { store, version, row, column, value };
    return value;
  }

  private reset() {
    this.pairs = false;
    this.filters = { rows: initial(), columns: initial() };
    this.renderRoot.querySelector('.scroll')?.scrollTo(0, 0);
  }

  private matching(axis: Axis, items: MatrixItem[], linked: { has(id: string): boolean }) {
    const filter = this.filters[axis];
    const query = plain(filter.query.trim());
    return items.filter(item => (!filter.gaps || !linked.has(item.id)) &&
      (!query || plain(item.name).includes(query) || plain(item.id).includes(query)));
  }

  private windowFor(axis: Axis, matches: MatrixItem[]) {
    const filter = this.filters[axis];
    const size = limit[axis];
    const lastPage = Math.max(0, Math.ceil(matches.length / size) - 1);
    const page = Math.min(filter.page, lastPage);
    const start = page * size;
    const visible = matches.slice(start, start + size);
    const rows = axis === 'rows';
    const set = (next: Partial<typeof filter>) => {
      const other = rows ? 'columns' : 'rows';
      const resetBoth = this.pairs && next.query !== undefined;
      this.filters = { ...this.filters, [axis]: { ...filter, page: 0, ...next },
        ...(resetBoth ? { [other]: { ...this.filters[other], page: 0 } } : {}) };
      const scroll = this.renderRoot.querySelector('.scroll');
      if (scroll) {
        if (rows || resetBoth) scroll.scrollTop = 0;
        if (!rows || resetBoth) scroll.scrollLeft = 0;
      }
    };
    const label = t(rows ? 'archi.matrix.findRow' : 'archi.matrix.findColumn');
    const range = visible.length ? t('archi.matrix.range', {
      first: String(start + 1), last: String(start + visible.length), total: String(matches.length),
    }) : t('archi.matrix.noMatches');
    const controls = html`<div class="axis" role="group" aria-label=${label}>
      <input type="search" aria-label=${label} placeholder=${label} .value=${filter.query}
        @input=${(e: Event) => set({ query: (e.target as HTMLInputElement).value })} />
      <label><input type="checkbox" ?disabled=${this.pairs} .checked=${filter.gaps}
        @change=${(e: Event) => set({ gaps: (e.target as HTMLInputElement).checked })} />${t('archi.matrix.unlinked')}</label>
      <button aria-label=${t(rows ? 'archi.matrix.prevRow' : 'archi.matrix.prevColumn')}
        ?disabled=${!page} @click=${() => set({ page: page - 1 })}>‹</button>
      <span class="range" aria-live="polite">${range}</span>
      <button aria-label=${t(rows ? 'archi.matrix.nextRow' : 'archi.matrix.nextColumn')}
        ?disabled=${page === lastPage} @click=${() => set({ page: page + 1 })}>›</button>
    </div>`;
    return { controls, visible };
  }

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
    const { rows, columns, marks, how, used } = this.current(row, column);
    let matchedRows = this.matching('rows', rows, marks);
    let matchedColumns = this.matching('columns', columns, used);
    // Compute the intersection across *all* search results, not just this page.
    if (this.pairs) {
      const candidates = new Set(matchedColumns.map(c => c.id));
      const partners = new Set<string>();
      matchedRows = matchedRows.filter(r => {
        let found = false;
        for (const id of marks.get(r.id)?.keys() ?? []) {
          if (candidates.has(id)) { partners.add(id); found = true; }
        }
        return found;
      });
      matchedColumns = matchedColumns.filter(c => partners.has(c.id));
    }
    const vertical = this.windowFor('rows', matchedRows);
    const horizontal = this.windowFor('columns', matchedColumns);
    const pageHasLink = !this.pairs || vertical.visible.some(r => horizontal.visible.some(c => marks.get(r.id)?.has(c.id)));
    const alone = { rows: rows.filter((r) => !marks.has(r.id)).length, columns: columns.filter((c) => !used.has(c.id)).length };
    return html`<div class="box" role="region" aria-label=${t('archi.matrix.title')}>
      <header><h3>${t('archi.matrix.title')}</h3>
        ${this.pick(t('archi.matrix.rows'), row, types, (x) => { this.reset(); this.row = x; this.column = column; })} ×
        ${this.pick(t('archi.matrix.columns'), column, types, (x) => { this.reset(); this.column = x; this.row = row; })}
        <span class="soft">${alone.rows || alone.columns ? t('archi.matrix.alone', { rows: String(alone.rows), columns: String(alone.columns) }) : t('archi.matrix.complete')}</span><button @click=${this.reset}>${t('archi.matrix.clear')}</button>${close}</header>
      <div class="filters">${vertical.controls}${horizontal.controls}
        <label><input type="checkbox" .checked=${this.pairs} @change=${(e: Event) => {
          const { rows, columns } = this.filters;
          this.reset();
          this.pairs = (e.target as HTMLInputElement).checked;
          this.filters = { rows: { ...initial(), query: rows.query }, columns: { ...initial(), query: columns.query } };
        }} />${t('archi.matrix.related')}</label>
      </div>
      ${!pageHasLink && vertical.visible.length && horizontal.visible.length
        ? html`<div role="status">${t('archi.matrix.otherPage')}</div>` : nothing}
      ${marks.size ? html`<div class="key">${WAYS.filter((w) => [...how.values()].some((r) => [...r.values()].some((s) => s.has(w)))).map((w) => html`<span><b>${GLYPH[w]}</b> ${t(`archi.matrix.how.${w}`)}</span>`)}</div>` : nothing}
      <div class="scroll"><table>
        <thead><tr><th></th>${horizontal.visible.map((c) => this.name(c, !used.has(c.id)))}</tr></thead>
        <tbody>${vertical.visible.map((r) => html`<tr>${this.name(r, !marks.has(r.id))}${horizontal.visible.map((c) => {
          const by = marks.get(r.id)?.get(c.id);
          if (!by) return html`<td></td>`;
          const ways = WAYS.filter((w) => how.get(r.id)?.get(c.id)?.has(w));
          const says = `${r.name} × ${c.name}: ${ways.map((w) => t(`archi.matrix.how.${w}`)).join(' · ')}`;
          return html`<td><button title=${says} aria-label=${says} @click=${() => this.tell('matrix-chosen', by)}>${ways.map((w) => GLYPH[w]).join('')}</button></td>`;
        })}</tr>`)}</tbody></table></div></div>`;
  }
}
