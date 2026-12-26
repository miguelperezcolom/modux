/**
 * What a page is wired to: the forms and lists inside its content, and the use cases its buttons
 * fire. How it looks (columns, tabs, cards) is not edited here; what each piece means to the model
 * is. A page only fires what its content holds: the buttons of its bars generate nothing, so wiring
 * a page moves them in. Testable without a DOM.
 */
import type { ModuxCommand } from '../commands.js';
import type { ModuxModel, UiComponentNodeRef, UiPageRef, UseCaseRef } from '../model.js';
import { t } from '../i18n/index.js';

export const flatContent = (nodes: UiComponentNodeRef[] = []): UiComponentNodeRef[] =>
  nodes.flatMap((n) => [n, ...flatContent(n.children)]);
export const allUseCases = (m: ModuxModel): UseCaseRef[] => [...m.boundedContexts.flatMap((c) => c.useCases ?? []), ...(m.looseUseCases ?? [])];

export const FIRES = ['button', 'fab', 'form'];
export const LISTS = ['listing', 'crud'];

type NodePatch = Partial<{ [K in 'title' | 'text' | 'label' | 'useCaseId' | 'mappingId' | 'modelId' | 'queryServiceId' | 'queryOperationId' | 'fieldId' | 'stereotype' | 'detailPageId']: string | null }>;
/** The command replaces the whole configuration: what is not being changed goes along as it is. */
export function setNode(host: { pageId?: string; mockupId?: string }, n: UiComponentNodeRef, patch: NodePatch): ModuxCommand {
  return {
    kind: 'set-page-component', ...host, componentId: n.id,
    title: n.title, text: n.text, label: n.label, useCaseId: n.useCaseId, mappingId: n.mappingId, modelId: n.modelId,
    queryServiceId: n.queryServiceId, queryOperationId: n.queryOperationId, fieldId: n.fieldId, stereotype: n.stereotype,
    colspan: n.colspan, detailPageId: n.detailPageId, ...patch,
  };
}

let last = 0;
const fresh = (prefix: string) => { last = Math.max(Date.now(), last + 1); return `${prefix}-${last}`; };
const place = (pageId: string, componentKind: string, patch: NodePatch): ModuxCommand[] => {
  const id = fresh(componentKind);
  return [{ kind: 'add-page-component', pageId, componentId: id, componentKind }, setNode({ pageId }, { id, kind: componentKind }, patch)];
};
const mappingBetween = (m: ModuxModel, from?: string, to?: string) =>
  (from && to && from !== to ? m.modelMappings?.find((x) => x.sourceModelId === from && x.targetModelId === to)?.id : undefined) ?? null;

/** The model the page's form edits: what a button takes the data from. */
export const formModelOf = (page: UiPageRef) => flatContent(page.content).find((n) => n.kind === 'form' && n.modelId)?.modelId ?? page.modelId;

/** What the page showed without content, as content: from then on it is its content that counts. */
export function intoContent(m: ModuxModel, page: UiPageRef, formModel = page.modelId): ModuxCommand[] {
  const nodes = flatContent(page.content);
  const out: ModuxCommand[] = [];
  if (formModel && !nodes.some((n) => n.kind === 'form' || n.kind === 'field')) out.push(...place(page.id, 'form', { modelId: formModel }));
  for (const b of page.buttons ?? []) {
    if (!b.useCaseId) continue;
    const input = allUseCases(m).find((u) => u.id === b.useCaseId)?.inputModelId;
    out.push(...place(page.id, 'button', { label: b.label, useCaseId: b.useCaseId, mappingId: b.mappingId ?? mappingBetween(m, formModel, input) }),
      { kind: 'remove-page-button', pageId: page.id, useCaseId: b.useCaseId });
  }
  return out;
}

/** A button of the page fires the use case, with a form for its data when the page has none. */
export function fireFrom(m: ModuxModel, page: UiPageRef, useCaseId: string): ModuxCommand[] {
  const uc = allUseCases(m).find((u) => u.id === useCaseId);
  if (!uc || flatContent(page.content).some((n) => n.useCaseId === useCaseId)) return [];
  const form = formModelOf(page) ?? uc.inputModelId;
  const moved = intoContent(m, page, form);
  if (page.buttons?.some((b) => b.useCaseId === useCaseId)) return moved;
  return [...moved, ...place(page.id, 'button', { label: uc.name, useCaseId, mappingId: mappingBetween(m, form, uc.inputModelId) })];
}

/** The page shows a model in a form, or a query service in a list. */
export const showModel = (page: UiPageRef, modelId: string): ModuxCommand[] =>
  (page.content?.length ? place(page.id, 'form', { modelId }) : [{ kind: 'set-page-model', pageId: page.id, modelId }]);
export function listFrom(m: ModuxModel, page: UiPageRef, queryServiceId: string, queryOperationId?: string): ModuxCommand[] {
  if (page.type === 'CRUD') return [{ kind: 'set-page-listing', pageId: page.id, queryServiceId }];
  const operation = queryOperationId ?? m.boundedContexts.flatMap((c) => c.queryServices ?? []).find((q) => q.id === queryServiceId)?.operations?.[0]?.id;
  return [...intoContent(m, page), ...place(page.id, 'listing', { queryServiceId, queryOperationId: operation ?? null })];
}

/** A page of its own for a use case, opened from a menu entry (the one given, or a new one). */
export function screenFor(m: ModuxModel, useCaseId: string, appId: string, itemId?: string): { pageId: string; commands: ModuxCommand[] } {
  const uc = allUseCases(m).find((u) => u.id === useCaseId)!;
  const pageId = fresh('page');
  // model content: it is persisted, so it stays in the language it was written in
  const name = t('archi.default.screen', { name: uc.name });
  const entry = itemId ?? fresh('mi');
  return { pageId, commands: [
    { kind: 'create-ui-page', id: pageId, name },
    ...fireFrom(m, { id: pageId, name }, useCaseId),
    ...(itemId ? [] : [{ kind: 'add-menu-item', appId, itemId: entry, label: uc.name } as ModuxCommand]),
    { kind: 'set-menu-page', appId, itemId: entry, label: uc.name, pageId } as ModuxCommand,
  ] };
}

/** What takes a use case out of a page: its button goes, a form only stops firing it. */
export function stopFiring(page: UiPageRef, useCaseId: string): ModuxCommand[] {
  return [
    ...(page.buttons?.some((b) => b.useCaseId === useCaseId) ? [{ kind: 'remove-page-button', pageId: page.id, useCaseId } as ModuxCommand] : []),
    ...flatContent(page.content).filter((n) => n.useCaseId === useCaseId).map((n): ModuxCommand => (n.kind === 'button' || n.kind === 'fab'
      ? { kind: 'remove-page-component', pageId: page.id, componentId: n.id }
      : setNode({ pageId: page.id }, n, { useCaseId: null, mappingId: null }))),
  ];
}
