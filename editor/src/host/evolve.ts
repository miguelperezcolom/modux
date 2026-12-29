import { LitElement, css, html, nothing } from 'lit';
import { customElement, property, state } from 'lit/decorators.js';
import { language, LanguageController } from '../i18n/index.js';
import { catalogEntries } from '../archi-prototype/catalog.js';
import { project } from '../store/project.js';
import { applyReview } from '../store/design-review.js';
import { hostBridge } from './ide-fs.js';
import { ModelStore } from '../store/store.js';
import type { Review } from '../store/design-review.js';
import { evolvePlan, type Intent, type Check, type Reason } from '../store/evolve-plan.js';
import { evolveReview } from '../store/evolve-review.js';

type Level = ReturnType<typeof evolvePlan>['level'];
const levels: Level[] = ['LOCAL','COORDINATED','CRITICAL'];
type Pair = [string, string];
const tr = (en: string, es: string) => language() === 'es' ? es : en;
const intents: Record<Intent, Pair> = {
  presentation: ['Presentation','Presentación'], rule: ['Business rule','Regla de negocio'],
  data: ['Data','Datos'], contract: ['External contract','Contrato externo'],
  architecture: ['Architecture','Arquitectura'], sensitive: ['Sensitive operation','Operación sensible'],
};
const checks: Record<Check, Pair> = {
  visual: ['Inspect the affected views','Revisar las vistas afectadas'],
  validate: ['Run Check','Ejecutar Check'], generate: ['Regenerate and inspect the diff','Regenerar y revisar las diferencias'],
  scenarios: ['Run the linked scenarios','Ejecutar los escenarios vinculados'],
  invariants: ['Test invariant boundaries','Probar los límites de las invariantes'],
  contracts: ['Check consumer compatibility','Verificar la compatibilidad con los consumidores'],
  migration: ['Rehearse data migration','Ensayar la migración de datos'],
  permissions: ['Test permissions and isolation','Probar permisos y aislamiento'],
  architecture: ['Review dependencies and architecture','Revisar dependencias y arquitectura'],
  rollback: ['Rehearse rollback','Ensayar la reversión'], approval: ['Obtain approval','Solicitar aprobación'],
  documentation: ['Update affected documents','Actualizar los documentos afectados'],
};
const reasons: Record<Reason, Pair> = {
  intent: ['Declared intent','Intención declarada'], contract: ['Contract','Contrato'], data: ['Data','Datos'],
  security: ['Security','Seguridad'], scope: ['Shared scope','Ámbito compartido'],
  uncertain: ['Possible links','Enlaces posibles'], scenarios: ['Scenarios','Escenarios'], governance: ['Design records','Documentos de diseño'],
};
const value = (e: Event) => (e.target as HTMLInputElement).value;

@customElement('modux-evolve')
export class Evolve extends LitElement {
  readonly _language = new LanguageController(this);
  @property({ attribute: false }) store!: ModelStore;
  @property({ attribute: false }) commit!: (review: Review) => Promise<void>;
  @state() private supported = false;
  @state() private refresh = true;
  @state() private fillMissing = false;
  @state() private minimum: Level = 'LOCAL';
  @state() private level: Level = 'LOCAL';
  @state() private active = false;
  @state() private query = '';
  @state() private target = '';
  @state() private intent: Intent = 'rule';
  @state() private goal = '';
  @state() private plan?: ReturnType<typeof evolvePlan>;
  @state() private preview?: Review;
  @state() private error = '';
  @state() private busy = false;
  @state() private limit = 20;
  private entries: ReturnType<typeof catalogEntries> = [];
  private revision = '';
  private pending?: { level: Level };
  @state() private stale = false;
  @state() private closing = false;
  private baseline = '';
  private editing?: 'criterion' | 'description';
  private draft: Record<string,string> = {};
  get isOpen() { return this.active; }

  static styles = css`
    dialog { width:min(940px,92vw); max-height:88vh; padding:0; border:1px solid #becdd6; border-radius:12px;
      background:#f6f9fa; color:#152f43; font:14px/1.45 system-ui; overflow-wrap:anywhere }
    dialog::backdrop { background:#17334766 }
    header,footer { position:sticky; background:white; padding:12px 20px; display:flex; flex-wrap:wrap; align-items:center;
      gap:10px; border-block:1px solid #dae3e8; z-index:1 }
    header { top:0 } footer { bottom:0 } h2 { font-size:18px; margin:0 auto 0 0 }
    fieldset { border:none; margin:0; min-width:0; padding:16px 20px }
    section { background:white; border:1px solid #d5e0e5; border-radius:8px; padding:12px; margin-top:12px }
    .grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(255px,100%),1fr)); gap:12px }
    label { display:block; min-width:0; margin-bottom:6px } summary { cursor:pointer; font-weight:600 }
    input,textarea,select,button { padding:7px; color:inherit; font:inherit; background:white; border:1px solid #91a7b5; border-radius:5px }
    input,textarea,select { width:100%; box-sizing:border-box; margin-top:4px }
    input[type=checkbox] { width:auto; margin-right:6px }
    article { border-inline-start:3px solid #11665f; padding:4px 12px; background:white }
    article select { width:auto; margin-left:8px }
    button { cursor:pointer } .primary { background:#11665f; color:white } button:disabled { opacity:.55; cursor:default }
    strong { color:#075d58 } strong.critical,[role=alert] { color:#972d19 } p { margin:6px 0 }
    ul { padding-left:20px; margin:6px 0 } li { white-space:pre-wrap } footer span { flex:1 }
  `;

  private get dialog() { return this.renderRoot.querySelector('dialog')!; }
  async open(id?: string) {
    if (this.active) return;
    this.error = '';
    try { this.entries = catalogEntries(project(this.store)); }
    catch (e) { this.error = String(e); }
    this.target = this.entries.find(e => e.id === id)?.id ?? '';
    this.intent = 'rule';
    this.goal = this.query = '';
    this.plan = this.preview = undefined;
    this.active = true;
    this.supported = false;
    const bridge = hostBridge();
    // Older hosts can still stage edits and run Check.
    if (bridge) void bridge({ op:'canEvolve' }).then(ok => { this.supported = ok === true; }).catch(() => {});
    await this.updateComplete;
    this.dialog.showModal();
    window.addEventListener('keydown', this.guardKeys, true);
  }
  // Lit can remove the focused footer button. A subsequent Escape then targets
  // the document, and Chromium may force a repeated native close despite cancel.
  private readonly guardKeys = (e: KeyboardEvent) => {
    if (!this.dialog?.open) return;
    if (e.key === 'Escape' && !e.isComposing) {
      e.preventDefault();
      e.stopPropagation();
      this.requestClose();
    } else if (!e.composedPath().includes(this.dialog)) {
      // The shell handles Delete, paste and undo on window, even with no focused node.
      e.stopPropagation();
    }
  };
  disconnectedCallback() {
    window.removeEventListener('keydown', this.guardKeys, true);
    super.disconnectedCallback();
  }
  private requestClose() {
    if (this.busy) return;
    if (Object.entries(this.draft).some(([key,v]) => key === 'edit' ? v !== this.baseline : !!v)) {
      this.closing = true;
    } else this.dialog.close();
  }
  private reset() {
    this.level = 'LOCAL';
    this.stale = this.closing = false;
    this.draft = {};
    this.refresh = true;
    this.fillMissing = false;
    this.plan = this.preview = undefined;
    this.error = '';
  }
  private fresh() {
    if (this.revision !== JSON.stringify(this.store.toData())) {
      this.preview = undefined;
      this.stale = true;
      throw Error(tr('Catalog changed. Analyze again.', 'El catálogo ha cambiado. Vuelve a analizar.'));
    }
  }
  private async run(action: 'analyze' | 'preview' | 'apply' | 'check' | 'verify') {
    if (this.busy) return;
    this.error = '';
    try {
      if (action === 'analyze') {
        const entries = catalogEntries(project(this.store));
        const latest = entries.find(e => e.id === this.target);
        if (!latest || latest.kind !== this.entries.find(e => e.id === this.target)?.kind)
          throw Error(tr('Target changed. Copy your draft before discarding it.', 'El destino cambió. Copia el borrador antes de descartarlo.'));
        const plan = evolvePlan(this.store, this.target, this.intent);
        const field = this.field();
        if (this.stale && field !== this.editing) throw Error(tr('Target type changed.', 'El tipo de elemento ha cambiado.'));
        this.entries = entries;
        this.editing = field;
        this.baseline = field ? this.original(field) : '';
        this.revision = JSON.stringify(this.store.toData());
        this.stale = false;
        this.plan = plan;
        this.limit = 20;
      } else {
        this.fresh();
        if (action === 'preview') {
          this.preview = undefined;
          const read = (key: string) => this.draft[key] ?? '';
          const field = this.field();
          const name = read('name'), decision = read('decision'), rationale = read('rationale'), hlaId = read('hla');
          const review = evolveReview(this.store, {
            refresh: this.refresh, fillMissing: this.refresh && this.fillMissing,
            targetId: this.target,
            edit: field && this.draft.edit !== undefined && read('edit') !== this.baseline ? { field, value: read('edit') } : undefined,
            decision: name || decision || rationale || hlaId ? { name, decision, rationale, hlaId: hlaId || undefined } : undefined,
          });
          // Never downgrade the original risk. Reassess the exact command batch, including
          // automatic propagation. A proposed architecture decision always merits review.
          const proposed = ModelStore.from(structuredClone(this.store.toData()));
          applyReview(proposed, review);
          const next = evolvePlan(proposed, this.target, this.intent);
          const floor = Math.max(levels.indexOf(this.pending?.level ?? 'LOCAL'), levels.indexOf(this.plan!.level), levels.indexOf(next.level),
            next.scenarios.length ? levels.indexOf('COORDINATED') : 0);
          this.minimum = name ? 'CRITICAL' : levels[floor];
          if (levels.indexOf(this.level) < levels.indexOf(this.minimum)) this.level = this.minimum;
          this.preview = review;
          await this.updateComplete;
          this.renderRoot.querySelector('article')?.focus();
          this.renderRoot.querySelector('article')?.scrollIntoView({ block:'center' });
        } else if (this.preview) {
          this.busy = true;
          if (action === 'verify') {
            const bridge = hostBridge();
            if (!bridge || await bridge({ op:'canEvolve' }) !== true)
              throw Error(tr('Verification unavailable in this project.', 'Verificación no disponible en este proyecto.'));
            this.fresh();
          }
          if (this.preview.commands.length) await this.commit(this.preview);
          const pending = { level: this.level };
          if (this.preview.commands.length || action === 'verify') this.pending = pending;
          this.dialog.close();
          if (action === 'verify') this.dispatchEvent(new CustomEvent('verify-requested', {
            detail: { level: pending.level, revision: JSON.stringify(this.store.toData()),
              launched: () => { if (this.pending === pending) this.pending = undefined; } },
          }));
          if (action === 'check') this.dispatchEvent(new CustomEvent('check-requested'));
        }
      }
    } catch (e) {
      this.error = e instanceof Error ? e.message : String(e);
    } finally { this.busy = false; }
  }
  private field() {
    if (this.store.get('requirements', this.target)) return 'criterion';
    if (this.store.get('useCases', this.target)) return 'description';
    return undefined;
  }
  private original(field: string) {
    return String(this.store.get(field === 'criterion' ? 'requirements' : 'useCases', this.target)?.[field] ?? '');
  }
  private result() {
    const p = this.plan!;
    const docs = [...p.analyses.map(d => ({...d, type:'AF'})), ...p.designs.map(d => ({...d, type:'HLA'})),
      ...p.decisions.map(d => ({...d, type:'ADR'}))];
    const tasks = p.checks.map(key => tr(...checks[key]));
    const gaps: string[] = [];
    if (p.checks.includes('scenarios') && !p.scenarios.length)
      gaps.push(tr('No linked scenario. Add a regression case.', 'Falta un escenario vinculado. Añade una prueba de regresión.'));
    if (p.level !== 'LOCAL' && !p.designs.length)
      gaps.push(tr('No linked HLA. Verify ownership.', 'No hay HLA vinculado. Comprueba los responsables.'));
    const lines = [...p.affected.map(a => (a.possible ? '? ' : '') + a.kind + ' · ' + a.label + ' [' + a.id + ']'),
      ...docs.map(d => d.type + ' · ' + d.name + ' [' + d.id + ']'), ...p.scenarios.map(s => tr('Scenario','Escenario') + ' · ' + s.name + ' [' + s.ownerId + '/' + s.id + ']')];
    const field = this.editing;
    return html`
      <section>
        <strong class=${p.level.toLowerCase()}>${p.level}</strong> · ${p.reasons.map(r => tr(...reasons[r])).join(' · ')}
        ${gaps.map(gap => html`<p>⚠ ${gap}</p>`)}
        <div class="grid">
          <div><p><b>${tr('Review scope','Alcance de revisión')} (${lines.length})</b> · ? ${tr('possible','posible')}</p>
            <ul>${lines.slice(0,this.limit).map(l => html`<li>${l}</li>`)}</ul>
            ${lines.length > this.limit ? html`<button type="button" @click=${() => this.limit += 20}>${tr('More','Más')}</button>` : nothing}
          </div>
          <div><p><b>${tr('Pending checks','Comprobaciones pendientes')}</b></p><ul>${tasks.map(t => html`<li>${t}</li>`)}</ul></div>
        </div>
        ${p.decisions.map(d => {
          const adr = this.store.get('decisions', d.id);
          return html`<details><summary>ADR · ${d.name} · ${adr?.status}</summary><p>${adr?.decision}</p><p>${adr?.rationale}</p></details>`;
        })}
        <details><summary>${tr('Copy plan as Markdown','Copiar plan como Markdown')}</summary>
          <textarea readonly rows="8" .value=${['# ' + this.goal, this.target + ' · ' + this.intent + ' · ' + p.level,
            ...lines.map(l => '- ' + l), ...[...gaps, ...tasks].map(t => '- [ ] ' + t)].join('\n')}></textarea>
        </details>
      </section>
      <section @input=${(e:Event) => {
        const key = (e.target as HTMLInputElement).name;
        if (key === 'refresh') this.refresh = (e.target as HTMLInputElement).checked;
        else if (key === 'fillMissing') this.fillMissing = (e.target as HTMLInputElement).checked;
        else if (key === 'edit' && value(e) === this.baseline) delete this.draft.edit;
        else this.draft[key] = value(e);
        this.preview = undefined;
        if (!this.stale) this.error = '';
      }}>
        <label><input type="checkbox" name="refresh" .checked=${this.refresh}>${tr(
          'Refresh linked model artifacts in this preview', 'Actualizar los elementos vinculados en esta vista previa')}</label>
        ${this.refresh && field ? html`<label><input type="checkbox" name="fillMissing" .checked=${this.fillMissing}>${tr(
          'Initialize empty use case descriptions from linked criteria', 'Completar descripciones vacías a partir de los criterios vinculados')}</label>` : nothing}
        ${field && this.draft.edit !== undefined && this.draft.edit !== this.baseline
          ? html`<p>${tr('Catalog value','Valor del catálogo')} · ${this.baseline}</p>` : nothing}
        ${field ? html`<label>${field === 'criterion' ? tr('Acceptance criterion','Criterio de aceptación') : tr('Use case description','Descripción del caso de uso')}
          <textarea name="edit" rows="2" .value=${this.draft.edit ?? this.baseline}></textarea></label>` : nothing}
        <details ?open=${!field}><summary>${tr('Propose a decision','Proponer una decisión')}</summary>
          <div class="grid"><label>${tr('Name','Nombre')}<input name="name"></label>
          <label>HLA<select name="hla"><option value="" .selected=${!this.draft.hla}>—</option>
            ${this.draft.hla && !this.store.get('hlas', this.draft.hla)
              ? html`<option selected value=${this.draft.hla}>${tr('Missing','Ausente')} · ${this.draft.hla}</option>` : nothing}
            ${this.store.all('hlas').map(h => html`<option value=${h.id} .selected=${this.draft.hla === h.id}>${h.name} [${h.id}]</option>`)}
          </select></label></div>
          <label>${tr('Decision','Decisión')}<textarea name="decision"></textarea></label>
          <label>${tr('Rationale','Justificación')}<textarea name="rationale"></textarea></label>
        </details>
      </section>
      ${this.preview ? html`<article tabindex="-1">
        <ul>${this.preview.lines.map(l => html`<li>${l}</li>`)}</ul>
        ${this.pending ? html`<p>${tr('Pending edits keep the previous verification level as a minimum.',
          'Los cambios pendientes conservan el nivel de verificación anterior como mínimo.')}</p>` : nothing}
        <label>${tr('Verification level','Nivel de verificación')}
          <select ?disabled=${this.busy} name="level" @change=${(e:Event) => {
            const chosen = value(e) as Level;
            if (levels.indexOf(chosen) >= levels.indexOf(this.minimum)) this.level = chosen;
          }}>${levels.slice(levels.indexOf(this.minimum)).map(l => html`<option .selected=${this.level === l}>${l}</option>`)}</select>
        </label>
        <p>${tr('Maven regenerates project outputs. Coordinated and critical runs also execute generated tests. Review remaining items separately.',
          'Maven regenera el proyecto. Los niveles coordinado y crítico también ejecutan pruebas generadas. Revisa los puntos pendientes.')}</p>
        <code>mvn -N modux:evolve -Dmodux.evolve.level=${this.level}</code>
        ${this.supported ? html`<p>${tr('Saves changes in this editor. Follow the build in your IDE.',
          'Se guardarán los cambios de este editor. Sigue la ejecución en el IDE.')}</p>`
          : html`<p>${tr('Run the command in a trusted project after saving.', 'Ejecuta el comando en un proyecto de confianza después de guardar.')}</p>`}
      </article>` : nothing}
    `;
  }
  render() {
    if (!this.active) return nothing;
    const q = this.query.trim().toLowerCase();
    const matches = this.entries.filter(e => (e.label+' '+e.kind+' '+e.id).toLowerCase().includes(q));
    const visible = matches.slice(0,40);
    const selected = this.entries.find(e => e.id === this.target);
    if (selected && !visible.includes(selected)) visible.unshift(selected);
    return html`<dialog aria-label="Evolve" @close=${() => {
        window.removeEventListener('keydown', this.guardKeys, true);
        this.active = false; this.entries = []; this.revision = ''; this.reset(); }}
      @keydown=${(e:KeyboardEvent) => e.stopPropagation()}
      @cancel=${(e:Event) => { e.preventDefault(); this.requestClose(); }}>
      <header><h2>Evolve</h2><button ?disabled=${this.busy} @click=${this.requestClose}>${tr('Close','Cerrar')}</button></header>
      <form @submit=${(e:Event) => e.preventDefault()}><fieldset ?disabled=${this.busy}>
        <fieldset style="padding:0" ?disabled=${!!this.plan}>
          <div class="grid">
            <label>${tr('Search','Buscar')} (${matches.length})<input type="search" @input=${(e:Event) => { this.query = value(e); this.target = ''; }}></label>
            <label>${tr('Target','Elemento')}<select name="target" @input=${(e:Event) => this.target = value(e)}>
              <option value="" .selected=${!selected}>—</option>
              ${visible.map(e => html`<option value=${e.id} .selected=${e === selected}>${e.label} · ${e.kind} [${e.id}]</option>`)}
            </select></label>
            <label>${tr('Intent','Intención')}<select name="intent" @input=${(e:Event) => this.intent = value(e) as Intent}>
              ${(Object.keys(intents) as Intent[]).map(k => html`<option value=${k} .selected=${this.intent === k}>${tr(...intents[k])}</option>`)}
            </select></label>
          </div>
          <label>${tr('Desired change · planning only','Cambio deseado · solo para el plan')}
            <input name="goal" @input=${(e:Event) => this.goal = value(e)}></label>
        </fieldset>
        ${this.plan ? this.result() : nothing}
      </fieldset></form>
      <footer>${this.closing ? html`<span>${tr('Discard unsaved proposal?', '¿Descartar los cambios sin aplicar?')}</span>
        <button @click=${() => this.closing = false}>${tr('Keep editing','Seguir editando')}</button>
        <button @click=${() => this.dialog.close()}>${tr('Discard and close','Descartar y cerrar')}</button>`
        : html`<span role="alert">${this.error}</span>
        ${this.stale ? html`<button @click=${() => this.reset()}>${tr('Discard draft','Descartar borrador')}</button>
          <button @click=${() => this.run('analyze')}>${tr('Analyze again','Volver a analizar')}</button>`
          : !this.plan ? html`<button class="primary" ?disabled=${!selected || !this.goal.trim()} @click=${() => this.run('analyze')}>${tr('Analyze','Analizar')}</button>`
          : html`${this.preview && this.supported ? html`<button class="primary" ?disabled=${this.busy}
              @click=${(e:MouseEvent) => e.detail < 2 && this.run('verify')}>
              ${this.preview.commands.length ? tr('Apply, save and verify','Aplicar, guardar y verificar') : tr('Save and verify','Guardar y verificar')}
              · ${this.level}</button>` : nothing}
            ${this.preview ? html`<button ?disabled=${this.busy} @click=${() => this.run('check')}>
              ${tr('Apply, save all edits and run Check','Aplicar, guardar todo y ejecutar Check')}</button>` : nothing}
            <button ?disabled=${this.busy} @click=${() => this.reset()}>${tr('Discard draft','Descartar borrador')}</button>
            ${this.preview
              ? html`<button ?disabled=${this.busy || !this.preview.commands.length} @click=${(e:MouseEvent) => e.detail < 2 && this.run('apply')}>${tr('Apply','Aplicar')}</button>`
              : html`<button class="primary" @click=${() => this.run('preview')}>${tr('Preview','Vista previa')}</button>`}`}`}
      </footer>
    </dialog>`;
  }
}
