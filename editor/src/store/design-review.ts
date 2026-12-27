import { applyAll } from './apply.js';
import { ModelStore, asList, type Element as Item } from './store.js';
import type { Command } from './spec.js';

export interface Assignment {
  id: string;
  context: string;
  service: string;
  port: string;
  role: string;
  exposure: 'internal' | 'rest' | 'screen';
  fields: string;
  idempotent: boolean;
}

export interface Design {
  analysisId: string;
  assignments: Assignment[];
  result: string;
  scope: string;
  event: string;
}

export interface Review {
  revision: string;
  commands: Command[];
  lines: string[];
}

const uid = () => 'item-' + crypto.randomUUID();
export const title = (item: Item) => String(item.name || item.id);
const slug = (name: string) => name.replace(/([a-z])([A-Z])/g, '$1-$2').toLowerCase();
const supported = ['string', 'integer', 'number', 'bool', 'date', 'time', 'dateTime'];
function identifier(value: string) {
  if (!/^[A-Za-z][A-Za-z0-9]*$/.test(value)) throw Error('Use an identifier starting with a letter: ' + value);
  return value;
}

function fields(text: string) {
  const seen = new Set<string>();
  return text.trim().split(/[\s,]+/).map(entry => {
    const [name, type = 'string', ...extra] = entry.split(':');
    if (!/^[a-z][A-Za-z0-9]*$/.test(name) || seen.has(name)) throw Error('Invalid or repeated field: ' + name);
    if (extra.length || !supported.includes(type))
      throw Error('Unsupported field ' + entry + '. Choose ' + supported.join(', ') + '. No type conversion was applied.');
    seen.add(name);
    return { id: uid(), name, type, basicType: true };
  });
}

export function linkedCriteria(store: ModelStore, id: string) {
  return store.all('requirements').filter(r => asList(r.resolvedByIds).includes(id))
    .map(r => [r.code, r.criterion].filter(Boolean).join(' ')).join('\n');
}

export function assignments(store: ModelStore, analysis: Item): Assignment[] {
  return asList(analysis.useCaseIds).map(id => {
    const context = store.all('boundedContexts').find(c => asList(c.useCaseIds).includes(id));
    const service = context && store.all('services').find(s =>
      asList(s.moduleIds).some(m => store.get('modules', m)?.boundedContextId === context.id));
    const role = store.all('roles').find(r => asList(r.allowedUseCaseIds).includes(id));
    return { id, context: context ? title(context) : '', service: service ? title(service) : '',
      port: String(service?.port ?? ''), role: role ? title(role) : '', exposure: 'internal', fields: '', idempotent: false };
  });
}

// Preview executes the same schema-checked commands against a private copy. Pending roles,
// contexts and services are immediately available to later rows in this batch.
export class Draft {
  readonly copy: ModelStore;
  readonly review: Review;
  constructor(source: ModelStore) {
    if (source.all('projects').length !== 1) throw Error('Open a catalog with exactly one project.');
    this.copy = ModelStore.from(structuredClone(source.toData()));
    this.review = { revision: revisionOf(source), commands: [], lines: [] };
  }
  send(...commands: Command[]) {
    applyAll(this.copy, commands);
    this.review.commands.push(...commands);
  }
  find(type: string, name: string) {
    const matches = this.copy.all(type).filter(x => title(x).toLowerCase() === name.toLowerCase());
    if (matches.length > 1 || (matches.length && title(matches[0]) !== name))
      throw Error('Ambiguous ' + type + ' name: ' + name);
    return matches[0] as Item | undefined;
  }
  set(type: string, id: string, values: Record<string, unknown>) {
    this.send(...Object.entries(values).map(([field, value]) => ({ kind: 'set-element-field', type, id, path: [field], value })));
  }
  add(type: string, name: string, values: Record<string, unknown> = {}) {
    if (!name.trim() || this.find(type, name)) throw Error('Missing or duplicate ' + type + ' name: ' + name);
    const id = uid();
    this.send({ kind: 'add-element', type, id, name });
    this.set(type, id, values);
    return id;
  }
  model(name: string, declaration: string) {
    const expected = fields(declaration);
    const previous = this.find('models', name);
    if (!previous) return this.add('models', name, {fields: expected});
    const actual = (previous.fields ?? []) as Item[];
    if (asList(previous.mixinModelIds).length || actual.length !== expected.length ||
      expected.some((field,i) => actual[i].name !== field.name || actual[i].type !== field.type
        || !actual[i].basicType || actual[i].collection || actual[i].modelId || actual[i].enum))
      throw Error('Incompatible existing model: ' + name);
    this.review.lines.push('Reuse model · ' + name);
    return previous.id;
  }
  ref(type: string, id: string, field: string, value: string) {
    this.send({ kind: 'add-reference', type, id, field, value });
  }
}

export function newAnalysis(store: ModelStore, name: string, objective: string, rows: string) {
  const draft = new Draft(store);
  const requirementIds: string[] = [], useCaseIds: string[] = [];
  if (!objective.trim() || !rows.trim()) throw Error('Enter an objective and at least one requirement.');
  for (const row of rows.trim().split('\n')) {
    const [code, action, criterion, category, ...extra] = row.split('|').map(v => v.trim());
    if (!code || !action || !criterion || extra.length || draft.copy.all('requirements').some(r => r.code === code))
      throw Error('Enter a unique code, case and criterion: ' + row);
    const id = draft.add('useCases', identifier(action));
    useCaseIds.push(id);
    requirementIds.push(draft.add('requirements', code, { code, criterion, category: category || '',
      kind: category ? 'NON_FUNCTIONAL' : 'FUNCTIONAL', resolvedByIds: [id] }));
    draft.review.lines.push(code + ' → ' + action + ' · ' + criterion);
  }
  draft.add('functionalAnalyses', name, { objective, requirementIds, useCaseIds });
  return draft.review;
}

function owner(draft: Draft, row: Assignment) {
  const store = draft.copy, project = store.all('projects')[0];
  const service = draft.find('services', identifier(row.service));
  const port = Number(row.port);
  if (!Number.isInteger(port) || port < 1024 || port > 65535 || (service && service.port !== port)
      || store.all('services').some(s => s.id !== service?.id && s.port === port))
    throw Error('Check the port for ' + row.service);
  const context = draft.find('boundedContexts', identifier(row.context));
  const previous = store.all('boundedContexts').filter(c => asList(c.useCaseIds).includes(row.id));
  if (previous.some(c => c.id !== context?.id)) throw Error('Move existing cases on the diagram before changing ownership.');
  const id = context?.id ?? draft.add('boundedContexts', row.context);
  const modules = store.all('modules').filter(m => m.boundedContextId === id);
  const attached = modules.filter(m => asList(service?.moduleIds).includes(m.id));
  if (modules.length && !attached.length) throw Error('Context already belongs to another service: ' + row.context);
  if (!modules.length) {
    const moduleId = draft.add('modules', row.context, { boundedContextId: id, main: !asList(service?.moduleIds).length });
    if (service) draft.ref('services', service.id, 'moduleIds', moduleId);
    else draft.ref('projects', project.id, 'serviceIds',
      draft.add('services', row.service, { port, moduleIds: [moduleId] }));
  }
  if (!previous.length) draft.send({ kind: 'set-use-case-context', id: row.id, boundedContextId: id });
  return id;
}

export function reviewDesign(store: ModelStore, design: Design) {
  const draft = new Draft(store), copy = draft.copy;
  const analysis = copy.get('functionalAnalyses', design.analysisId);
  const ids = asList(analysis?.useCaseIds);
  if (!analysis || !ids.length || ids.length !== design.assignments.length
      || ids.some(id => design.assignments.filter(r => r.id === id).length !== 1))
    throw Error('Review every use case of the selected analysis.');
  const scope = design.scope.trim();
  if (scope && !/^[a-z][A-Za-z0-9]*$/.test(scope)) throw Error('Enter one additional scope field name.');
  const identity = 'tenantId ' + scope;
  const views = new Map<string, string>(), screens = new Set<string>();
  for (const row of design.assignments) {
    const uc = copy.get('useCases', row.id);
    if (!uc) throw Error('Missing use case ' + row.id);
    if (uc.inputModelId || uc.outputModelId || uc.exposedAsRest || uc.exposedAsUi || uc.publicAccess
        || uc.policy || uc.permissionId || asList(uc.allowedScopes).length)
      throw Error('Existing contract or policy on ' + title(uc) + '. Edit it in All fields.');
    const name = identifier(title(uc));
    const context = owner(draft, row);
    if (!/^[A-Za-z][A-Za-z0-9_-]*$/.test(row.role)) throw Error('Choose a named role for ' + name);
    const role = draft.find('roles', row.role);
    if (role?.anonymous) throw Error('Anonymous role: ' + row.role);
    const actor = role?.id ?? draft.add('roles', row.role);
    const old = copy.all('roles').filter(r => asList(r.allowedUseCaseIds).includes(row.id));
    if (old.length > 1 || old.some(r => r.anonymous) || asList(uc.allowedRoles).some(v =>
      !old.some(r => r.id === v || r.name === v))) throw Error('Review existing permissions for ' + name + ' in All fields.');
    for (const r of old) if (r.id !== actor) {
      draft.send({ kind: 'remove-reference', type: 'roles', id: r.id, field: 'allowedUseCaseIds', value: uc.id });
      draft.review.lines.push('Remove ' + title(r) + ' from ' + name);
    }
    draft.ref('roles', actor, 'allowedUseCaseIds', uc.id);
    const base = '/' + slug(row.context);
    let output = views.get(context);
    if (!output) {
      output = draft.model(row.context + 'View', identity + ' ' + design.result);
      views.set(context, output);
      const index = draft.find('readModels', row.context + 'Index');
      if (index && (index.boundedContextId !== context || index.modelId !== output))
        throw Error('Different read model binding: ' + title(index));
      const read = index?.id ?? draft.add('readModels', row.context + 'Index', { modelId: output, boundedContextId: context,
        storageType: 'Relational', consistency: 'Eventual' });
      draft.ref('boundedContexts', context, 'readModelIds', read);
      draft.review.lines.push(row.service + ' (' + row.port + ') → ' + row.context + ' · ' + identity + ' ' + design.result);
      if (design.event) {
        const eventName = row.context + identifier(design.event);
        const payload = draft.model(eventName + 'Payload',identity + ' eventId subjectId version:integer occurredAt:dateTime correlationId');
        const event = draft.find('integrationEvents',eventName);
        if (event && (event.payloadModelId !== payload || event.boundedContextId !== context || event.schemaVersion !== '1'))
          throw Error('Different event binding: ' + eventName);
        if (!event) draft.add('integrationEvents', eventName, { boundedContextId: context, payloadModelId: payload,
          schemaVersion: '1', topicName: slug(eventName) + '.v1', routingKeyField: 'subjectId' });
        draft.review.lines.push('Event ' + eventName + ' v1 · ' + identity);
      }
    }
    const ui = row.exposure === 'screen', rest = row.exposure === 'rest';
    if (ui && !screens.has(context)) {
      screens.add(context);
      const existing = draft.find('pages', row.context + 'Page');
      if (existing && (existing.modelId !== output || existing.type !== 'FORM' || existing.route !== base))
        throw Error('Different page binding: ' + title(existing));
      const page = existing?.id ?? draft.add('pages', row.context + 'Page', { type: 'FORM', route: base, modelId: output });
      const screen = draft.find('uis',row.context + 'UI');
      if (screen && (screen.boundedContextId !== context || !asList(screen.pageIds).includes(page)))
        throw Error('Different screen binding: ' + title(screen));
      if (!screen) draft.add('uis', row.context + 'UI', { boundedContextId: context, path: base, pageIds: [page] });
      draft.review.lines.push('Form ' + base + ' → ' + row.context + 'View');
    }
    const input = draft.add('models', name + 'Input', { fields: fields(identity + ' requestId ' + row.fields) });
    const path = base + '/' + slug(name);
    const criteria = linkedCriteria(copy, row.id);
    draft.set('useCases', uc.id, {
      allowedRoles: [actor], inputModelId: input, outputModelId: output, exposedAsUi: ui, exposedAsRest: rest,
      ...(rest ? { restHttpMethod: 'POST', restPath: path } : {}),
      ...(row.idempotent ? { idempotencyEnabled: true, idempotencyKeyField: 'requestId' } : {}),
    });
    draft.review.lines.push(row.role + ' → ' + name + ' · ' + (rest ? 'POST /v1' + path : row.exposure)
      + ' · ' + row.fields + (row.idempotent ? ' · idempotency key requestId' : ''));
    if (criteria) draft.review.lines.push('Current criteria · ' + criteria);
    if (uc.description && criteria && uc.description !== criteria)
      draft.review.lines.push('Review description separately · ' + String(uc.description));
  }
  return draft.review;
}

/** A live store keeps the empty list of a type whose last element was removed or undone; a copy does not. */
function revisionOf(store: ModelStore) {
  return JSON.stringify(ModelStore.from(store.toData()).toData());
}

export function applyReview(store: ModelStore, review: Review) {
  if (revisionOf(store) !== review.revision) throw Error('The catalog changed. Preview the design again.');
  return applyAll(store, review.commands);
}
