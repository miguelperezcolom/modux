import { html, nothing } from 'lit';
import { t, type MessageKey } from '../i18n/index.js';
import type { ModuxModel, WorkflowRef, WorkflowStepRef } from '../model.js';
import type { PropsHost } from './element-props.js';
import { allUseCases } from './page-content.js';

/** The engine reserves an expiry destination for one timeout. It cannot also
 * be reached normally, or be a predecessor of the task that would time out. */
export function expiryOptions(model: ModuxModel, workflow: WorkflowRef, step: WorkflowStepRef) {
  const blocked = new Set([step.id]);
  for (const other of workflow.steps) {
    if (other.timeoutStepId && other.id !== step.id) blocked.add(other.timeoutStepId);
    if (other.dependsOnStepIds?.length) blocked.add(other.id);
  }
  for (const gate of model.workflowGateways ?? []) for (const id of gate.targetIds ?? []) blocked.add(id);
  const seen = new Set<string>();
  const visit = (id: string) => {
    if (seen.has(id)) return;
    seen.add(id);
    blocked.add(id);
    workflow.steps.find(s => s.id === id)?.dependsOnStepIds?.forEach(visit);
    workflow.steps.filter(s => s.timeoutStepId === id).forEach(s => visit(s.id));
    for (const gate of model.workflowGateways ?? []) if (gate.targetIds?.includes(id)) gate.sourceIds?.forEach(visit);
  };
  visit(step.id);
  return workflow.steps.filter(s => !blocked.has(s.id));
}

export function workflowStepPanel({ model, run }: PropsHost, id: string) {
  const workflow = model.workflows?.find(w => w.steps.some(s => s.id === id));
  const step = workflow?.steps.find(s => s.id === id);
  if (!workflow || !step) return nothing;
  const set = (field: string, value: string) => run({
    kind: 'set-element-field', type: 'workflows', id: workflow.id, path: ['steps', id, field], value: value || undefined,
  });
  const choice = (key: MessageKey, field: string, options: { id: string; name: string }[], current?: string,
                  disabled = false) => html`
    <label for=${'wf-' + field}>${t(key)}</label>
    <select id=${'wf-' + field} ?disabled=${disabled}
        @change=${(e: Event) => set(field, (e.target as HTMLSelectElement).value)}>
      <option value="" .selected=${!current}>${t('archi.props.none')}</option>
      ${current && !options.some(o => o.id === current)
        ? html`<option value=${current} selected disabled>⚠ ${current}</option>` : nothing}
      ${options.map(o => html`<option value=${o.id} .selected=${o.id === current}>${o.name}</option>`)}
    </select>`;
  const expiry = expiryOptions(model, workflow, step);
  const canExpire = !!step.deadline && !step.escalationRoleId;
  return html`
    ${choice('archi.review.role', 'roleId', model.actors ?? [], step.roleId,
      !step.roleId && !!(step.targetUseCaseId || step.agentId))}
    ${(step.roleId || step.formPageId) ? choice('archi.review.form', 'formPageId',
      (model.pages ?? []).filter(page => page.type === 'FORM' || page.type === 'WIZARD'), step.formPageId) : nothing}
    ${choice('archi.review.call', 'targetUseCaseId', allUseCases(model), step.targetUseCaseId,
      !step.targetUseCaseId && !!(step.roleId || step.agentId || step.formPageId))}
    <label for="wf-deadline">${t('archi.review.deadline')}</label>
    <input id="wf-deadline" placeholder="PT4H" .value=${step.deadline ?? ''} ?required=${!!step.timeoutStepId}
      @keydown=${(e: KeyboardEvent) => { e.stopPropagation(); if (e.key === 'Enter') (e.target as HTMLElement).blur(); }}
      @change=${(e: Event) => {
        const input = e.target as HTMLInputElement;
        input.value = input.value.trim();
        if (input.reportValidity()) set('deadline', input.value);
        else input.value = step.deadline ?? '';
      }} />
    ${choice('archi.review.expiry', 'timeoutStepId', canExpire ? expiry : [], step.timeoutStepId, !canExpire && !step.timeoutStepId)}
    <div class="hintx" style="grid-column:1/-1">${t(step.escalationRoleId ? 'archi.review.escalates' : 'archi.review.hint')}</div>`;
}
