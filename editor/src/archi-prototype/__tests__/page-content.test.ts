import { describe, expect, it } from 'vitest';
import { apply } from '../../store/apply.js';
import { project } from '../../store/project.js';
import { ModelStore } from '../../store/store.js';
import type { ModuxCommand } from '../../commands.js';
import { fireFrom, flatContent, intoContent, screenFor } from '../page-content.js';
import { layoutFileFor } from '../element-props.js';
import { viewConnections } from '../view-connect.js';
import { lineRemoval, modelLines } from '../view-lines.js';
import { viewEdges } from '../view-edges.js';

const hello = () => ModelStore.from({
  boundedContexts: [{ id: 'bc', name: 'Hi', useCaseIds: ['greet'] }],
  useCases: [{ id: 'greet', name: 'Greet', inputModelId: 'in', outputModelId: 'out', steps: [{ id: 'p', type: 'PublishDomainEvent' }] }],
  models: [{ id: 'in', name: 'In', fields: [{ id: 'f-name', name: 'name', basicType: true, type: 'string' }] },
    { id: 'out', name: 'Out', fields: [{ id: 'f-msg', name: 'message', basicType: true, type: 'string' }] },
    { id: 'form', name: 'Form', fields: [{ id: 'f-who', name: 'who', basicType: true, type: 'string' }] }],
  uiAdapters: [{ id: 'app', name: 'Hello', menuItems: [{ id: 'mi', label: 'Greet', useCaseId: 'greet' }] }],
  pages: [{ id: 'bare', name: 'Bare', type: 'PAGE', modelId: 'form', toolbar: [{ id: 'b', label: 'Go', useCaseId: 'greet' }] }],
  modelMappings: [{ id: 'mm', name: 'FormToIn', sourceModelId: 'form', targetModelId: 'in', rules: [] }],
});
const run = (s: ModelStore, commands: ModuxCommand[]) => commands.forEach((c) => apply(s, c as never));

describe('wiring a page', () => {
  it('gives a use case a page of its own, opened by the entry that fired it', () => {
    const s = hello();
    const made = screenFor(project(s), 'greet', 'app', 'mi');
    run(s, made.commands);
    const m = project(s), page = m.pages!.find((p) => p.id === made.pageId)!;
    expect(page.content!.map((n) => [n.kind, n.modelId, n.useCaseId])).toEqual([['form', 'in', undefined], ['button', undefined, 'greet']]);
    expect(m.uiApps![0].menuItems).toMatchObject([{ id: 'mi', pageId: made.pageId }]);
    expect(m.uiApps![0].menuItems![0].useCaseId).toBeUndefined();
  });
  it('moves the buttons of the bars into the content, with the form they read and its mapping', () => {
    const s = hello();
    run(s, intoContent(project(s), project(s).pages![0]));
    const page = project(s).pages![0];
    expect(page.buttons).toEqual([]);
    expect(page.content!.map((n) => [n.kind, n.label, n.modelId, n.useCaseId, n.mappingId])).toEqual([['form', undefined, 'form', undefined, undefined], ['button', 'Go', undefined, 'greet', 'mm']]);
    expect(fireFrom(project(s), page, 'greet')).toEqual([]);
  });
  it('draws what the content fires and shows, and deleting the line undoes it', () => {
    const s = hello();
    run(s, intoContent(project(s), project(s).pages![0]));
    const shown = new Map(['bare', 'greet', 'form'].map((id) => [id, { id }]));
    expect(viewEdges(project(s), shown as never).some((e) => e.id === 'ui-uc:bare->greet')).toBe(true);
    run(s, lineRemoval(project(s), 'ui-uc:bare->greet')!);
    expect(flatContent(project(s).pages![0].content).map((n) => n.kind)).toEqual(['form']);
    expect(modelLines(project(s)).some((l) => l.id === 'shows:bare->form')).toBe(true);
    run(s, lineRemoval(project(s), 'shows:bare->form')!);
    expect(modelLines(project(s)).some((l) => l.id === 'shows:bare->form')).toBe(false);
  });
  it('offers the page from the line between the interface and the use case', () => {
    const s = hello(), m = project(s);
    const options = viewConnections(m, { id: 'app', label: 'Hello' }, { id: 'greet', label: 'Greet' }, (c) => run(s, [c]));
    expect(options.map((o) => o.id)).toEqual(['menu-screen']);
    options[0].apply();
    expect(project(s).pages).toHaveLength(2);
    expect(project(s).uiApps![0].menuItems).toHaveLength(1);
  });
});

describe('mapping fields', () => {
  const rules = (s: ModelStore) => s.get('modelMappings', 'mm')?.rules;
  it('says the whole rule of a field, and takes it out when nothing fills it', () => {
    const s = hello();
    run(s, [{ kind: 'set-mapping-field', id: 'mm', targetId: 'f-name', sourceId: 'f-who' }]);
    run(s, [{ kind: 'set-mapping-field', id: 'mm', targetId: 'f-name', transform: 'TEMPLATE', argument: 'Hi {who}' }]);
    expect(rules(s)).toHaveLength(1);
    expect(project(s).modelMappings![0].rules).toMatchObject([{ targetFieldId: 'f-name', transform: 'TEMPLATE', argument: 'Hi {who}' }]);
    run(s, [{ kind: 'set-mapping-field', id: 'mm', targetId: 'f-name' }]);
    expect(rules(s) ?? []).toEqual([]);
  });
  it('makes the result with a mapping before the event goes out', () => {
    const s = hello();
    run(s, [{ kind: 'add-mapping-step', useCaseId: 'greet', id: 'st', mappingId: 'mm' }, { kind: 'add-mapping-step', useCaseId: 'greet', id: 'again', mappingId: 'mm' }]);
    expect((s.get('useCases', 'greet')?.steps as { type: string }[]).map((x) => x.type)).toEqual(['ApplyModelMapping', 'PublishDomainEvent']);
  });
});

describe('who draws a page', () => {
  it('names a file nobody else has, from the name of the page', () => {
    const pages = [{ id: 'a', name: 'Saludar otra vez', layoutFile: 'saludar-otra-vez.ui.yaml' }, { id: 'b', name: 'Saludar otra vez' }, { id: 'c', name: '¡Añadir!' }, { id: 'd', name: '…' }];
    const file = (id: string) => layoutFileFor({ boundedContexts: [], pages } as never, pages.find((p) => p.id === id)!);
    expect(['a', 'b', 'c', 'd'].map(file)).toEqual(['saludar-otra-vez.ui.yaml', 'saludar-otra-vez-2.ui.yaml', 'anadir.ui.yaml', 'page.ui.yaml']);
  });
});
