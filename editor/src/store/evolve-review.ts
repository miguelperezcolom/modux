import { catalogEntries } from '../archi-prototype/catalog.js';
import { Draft, title, type Review } from './design-review.js';
import { refreshArtifacts } from './evolve-refresh.js';
import { project } from './project.js';
import { everything, fieldsOf, type Located } from './schema.js';
import type { ModelStore } from './store.js';

export interface Evolution {
  targetId: string;
  refresh?: boolean;
  fillMissing?: boolean;
  edit?: { field: 'criterion' | 'description'; value: string };
  decision?: { name: string; decision: string; rationale: string; hlaId?: string };
}

function required(value: string, label: string) {
  if (typeof value !== 'string' || !value.trim()) throw Error('Enter ' + label + '.');
  return value.trim();
}

function attach(draft: Draft, type: string, id: string, decisionId: string) {
  const item = draft.copy.get(type, id);
  if (!item) throw Error('Unknown ' + type + ' item: ' + id);
  const previous = item.decisionIds ?? [];
  if (!Array.isArray(previous) || previous.some(v => typeof v !== 'string' || !v.trim()))
    throw Error('Check the existing decision links on ' + id + '.');
  draft.ref(type, id, 'decisionIds', decisionId);
  draft.review.lines.push('Append ADR to ' + title(item) + ' [' + id + '] · ' + JSON.stringify(previous)
    + ' → ' + JSON.stringify([...previous, decisionId]));
}

/** Preview explicit edits and, on request, their linked derivatives. Applying it still goes through applyReview. */
export function evolveReview(store: ModelStore, { targetId, edit, decision, refresh, fillMissing }: Evolution): Review {
  if (!edit && !decision && refresh !== true) throw Error('Choose a text change or propose a decision.');
  const draft = new Draft(store);
  const { copy, review } = draft;
  const target = catalogEntries(project(copy)).find(entry => entry.id === targetId);
  if (!target || typeof targetId !== 'string' || !targetId.trim()) throw Error('Choose an existing catalog target.');

  // The drawing deduplicates IDs. Check the original pieces before selecting a writable owner.
  let found: Located | undefined;
  for (const item of everything(copy)) {
    if (item.id !== targetId) continue;
    if (found) throw Error('Ambiguous target ID: ' + targetId);
    found = item;
  }
  const owner = found && !found.path.length ? found : undefined;
  const label = target.label + ' [' + targetId + ']';
  review.lines.push('Target · ' + label);

  if (edit) {
    const field = owner?.type === 'requirements' ? 'criterion' : owner?.type === 'useCases' ? 'description' : undefined;
    if (!owner || !field || field !== edit.field) throw Error('Edit only a requirement criterion or a use case description.');
    const before = copy.get(owner.type, targetId)![field];
    if (before !== undefined && typeof before !== 'string') throw Error('Check the existing ' + field + '.');
    const after = required(edit.value, 'a new ' + field);
    if (before === after) throw Error('The ' + field + ' is unchanged.');
    draft.set(owner.type, targetId, { [field]: after });
    review.lines.push('Before · ' + field + ' · ' + (before ?? '(unset)'), 'After · ' + field + ' · ' + after);
  }

  let proposed: string | undefined;
  if (decision) {
    const native = owner && fieldsOf(owner.def).some(f => f.name === 'decisionIds' && f.kind === 'refs');
    const name = required(decision.name, 'an ADR name');
    const text = required(decision.decision, 'the decision');
    const rationale = (native ? '' : 'Target: ' + targetId + ' · ' + target.label + '\n') + required(decision.rationale, 'a rationale');
    const source = native ? undefined : 'modux:target:' + targetId;
    const id = draft.add('decisions', name, { status: 'PROPOSED', decision: text, rationale, ...(source ? { source } : {}) });
    proposed = id;
    review.lines.push('New ADR · ' + name + ' [' + id + '] · PROPOSED · Project ' + copy.all('projects')[0].id,
      'Decision · ' + text, 'Rationale · ' + rationale);
    if (source) review.lines.push('Source · ' + source);
    if (native) attach(draft, owner.type, targetId, id);
    if (decision.hlaId !== undefined) attach(draft, 'hlas', required(decision.hlaId, 'an HLA ID'), id);
  }
  if (refresh === true) refreshArtifacts(store, draft, targetId, fillMissing === true,
    decision?.hlaId === undefined ? proposed : undefined);
  return review;
}
