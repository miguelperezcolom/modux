import { t, type MessageKey } from '../i18n/index.js';
import type { ProcessRef, WorkflowRef, WorkflowStepRef } from '../model.js';
import type { ModelStore } from '../store/store.js';

type Step = WorkflowStepRef & { useCaseId?: string };

/** A reading order only. Independent steps share a layer, retaining their declaration order. */
function ordered(steps: Step[]) {
  const remaining = new Set(steps);
  const known = new Set(steps.map(s => s.id));
  const read = new Set<string>();
  const result: Step[] = [];
  while (remaining.size) {
    const ready = [...remaining].filter(s => s.dependsOnStepIds?.every(id => !known.has(id) || read.has(id)) ?? true);
    if (!ready.length) break; // cycles and their dependents are still readable
    for (const step of ready) {
      remaining.delete(step);
      read.add(step.id);
      result.push(step);
    }
  }
  return { steps: [...result, ...remaining], blocked: remaining };
}

export function walkthrough(flow: ProcessRef | WorkflowRef, store: ModelStore) {
  const { steps, blocked } = ordered(flow.steps);
  const names = new Map(steps.map(s => [s.id, s.name || s.id]));
  const cards = steps.map(step => {
    const links: { id: string; label: string }[] = [];
    const text: string[] = [];
    const gaps: string[] = [];
    function mention(bucket: string, id: string | undefined, key: MessageKey) {
      if (!id) return;
      const item = store.get(bucket, id);
      if (!item) {
        gaps.push(t('archi.walk.broken', { id }));
        return;
      }
      const label = String(item.name || id);
      text.push(t(key, { name: label }));
      if (!links.some(link => link.id === id)) links.push({ id, label });
    }
    const dependencies = step.dependsOnStepIds ?? [];
    for (const id of dependencies) if (!names.has(id)) gaps.push(t('archi.walk.missingStep', { id }));
    if (blocked.has(step)) gaps.push(t('archi.walk.cycle'));
    if (dependencies.length) text.push(t('archi.walk.after', { names: dependencies.map(id => names.get(id) ?? id).join(', ') }));
    if (step.emittedEventName) text.push(t('archi.walk.emit', { name: step.emittedEventName }));
    const human = step.roleId || step.type === 'USER_TASK' || step.type === 'HUMAN';
    const target = step.targetUseCaseId || step.useCaseId;
    if (human && !step.roleId) gaps.push(t('archi.walk.needRole'));
    if (!human && !target && !step.handoffWorkflowId && !step.agentId &&
        ['AUTOMATED', 'ACTION', 'TASK', ''].includes(step.type ?? '')) {
      gaps.push(t('archi.walk.needAction'));
    }
    mention('roles', step.roleId, 'archi.walk.role');
    mention('pages', step.formPageId, 'archi.walk.form');
    mention('aiAgents', step.agentId, 'archi.walk.agent');
    mention('useCases', target, 'archi.walk.action');
    mention('workflows', step.handoffWorkflowId, 'archi.walk.handoff');
    if (step.deadline) text.push(t('archi.walk.due', { duration: step.deadline }));
    if (step.completionEventName) text.push(t('archi.walk.wait', { name: step.completionEventName }));
    mention('useCases', step.compensationUseCaseId, 'archi.walk.undo');
    return { step, text, links, gaps };
  });
  return { flow, cards };
}
