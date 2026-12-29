/**
 * What the model can say, read from its schema (`model-schema.json`, kept equal to the Java model
 * by `EditorSchemaTest`): every type of element, every field, and what a reference points at.
 *
 * The specific panels cover what is done every day, their own way. This is what guarantees that
 * nothing the model accepts is out of reach from the editor: a field added to the Java model shows
 * up here without writing a screen for it.
 */
import schema from './model-schema.json';
import type { Element, ModelStore, TypeName } from './store.js';

/** A `$defs` entry: an element, or a piece nested in one. */
export type DefName = string;

export type FieldKind =
  | 'text' | 'bool' | 'int' | 'number'
  /** One of `values`. */
  | 'enum'
  /** The id of another element, or several. */
  | 'ref' | 'refs'
  /** A list of texts; a list of lists of texts; texts by name. */
  | 'texts' | 'grid' | 'map'
  /** A nested piece of type `of`, or a list of them. */
  | 'object' | 'list';

export interface Field {
  name: string;
  kind: FieldKind;
  values?: string[];
  /** Known values of a text: it accepts others. */
  examples?: string[];
  of?: DefName;
  doc?: string;
}

interface Prop {
  type?: string; $ref?: string; items?: Prop; enum?: string[]; const?: string; examples?: string[];
  description?: string; additionalProperties?: unknown; properties?: Record<string, Prop>;
}
const DEFS = (schema as unknown as { $defs: Record<string, Prop> }).$defs;
const ROOTS = (schema as unknown as { properties: Record<TypeName, Prop> }).properties;
const defOf = (ref: string): DefName => ref.slice(ref.lastIndexOf('/') + 1);

/** Every type of element the model has, by the name of its directory. */
export const ROOT_TYPES: TypeName[] = Object.keys(ROOTS);
export const rootDef = (type: TypeName): DefName | undefined => {
  const ref = ROOTS[type]?.items?.$ref;
  return ref && defOf(ref);
};
export const typeDoc = (type: TypeName): string | undefined => ROOTS[type]?.description;

function read(name: string, p: Prop): Field {
  const base = { name, ...(p.description ? { doc: p.description } : {}) };
  if (p.$ref) {
    const of = defOf(p.$ref), def = DEFS[of];
    // an enumeration of one value is written as that value
    const values = def?.enum ?? (def?.const === undefined ? undefined : [def.const]);
    if (values) return { ...base, kind: 'enum', values };
    return def?.properties ? { ...base, kind: 'object', of } : { ...base, kind: 'map' };
  }
  if (p.enum) return { ...base, kind: 'enum', values: p.enum };
  if (p.type === 'array') {
    const items = p.items ?? {};
    if (items.$ref && DEFS[defOf(items.$ref)]?.properties) return { ...base, kind: 'list', of: defOf(items.$ref) };
    if (items.type === 'array') return { ...base, kind: 'grid' };
    return { ...base, kind: isReference(name) ? 'refs' : 'texts' };
  }
  if (p.type === 'boolean') return { ...base, kind: 'bool' };
  if (p.type === 'integer') return { ...base, kind: 'int' };
  if (p.type === 'number') return { ...base, kind: 'number' };
  return { ...base, kind: isReference(name) ? 'ref' : 'text', ...(p.examples ? { examples: p.examples } : {}) };
}

const isReference = (name: string) => name !== 'integrationId' && /[a-z0-9]Ids?$/.test(name);

/** What identifies an element goes first; the rest, in alphabetical order. */
const FIRST = ['id', 'name', 'title', 'label', 'type', 'description'];
const rank = (name: string) => { const i = FIRST.indexOf(name); return i < 0 ? FIRST.length : i; };

const fieldCache = new Map<DefName, Field[]>();
export function fieldsOf(def: DefName): Field[] {
  let fields = fieldCache.get(def);
  if (!fields) {
    fields = Object.entries(DEFS[def]?.properties ?? {}).map(([name, p]) => read(name, p))
      .sort((a, b) => rank(a.name) - rank(b.name) || a.name.localeCompare(b.name));
    fieldCache.set(def, fields);
  }
  return fields;
}

/** Step into a nested piece: a field, the position in a list, or the id of the item there. */
export type Path = (string | number)[];

/** The field a path ends in, or undefined when the model has no such thing. */
export function fieldAt(type: TypeName, path: Path): Field | undefined {
  let def = rootDef(type), field: Field | undefined;
  for (const [i, step] of path.entries()) {
    if (field?.kind === 'list') { // this step picks the item
      def = field.of;
      field = undefined;
      if (i === path.length - 1) return undefined;
      continue;
    }
    if (field) {
      if (field.kind !== 'object') return undefined;
      def = field.of;
    }
    field = fieldsOf(def ?? '').find((f) => f.name === step);
    if (!field) return undefined;
  }
  return field;
}

// ---- references -------------------------------------------------------------

/** Words that name a type otherwise than the type does. */
const ALIAS: Record<string, DefName[]> = {
  App: ['UiAdapterEntity'], Actor: ['RoleEntity'], Agent: ['AiAgentEntity'],
  Context: ['BoundedContextEntity'], Reads: ['AggregateEntity', 'ReadModelEntity', 'QueryServiceEntity'], ExternalUseCase: ['ExternalSystemUseCaseEntity'], ExternalTable: ['ExternalSystemTableEntity'],
};
/** Words shared by several types: a reference with one of them may be to any. */
const SHARED = new Set(['Operation', 'Event', 'Step', 'Field', 'Site']);

/** Words that say which end of something it is, not what it is: never those of a type that ends in one (EventAggregationSource). */
const ROLE = new Set(['Source', 'Target']);

/** What a decision may keep apart. A code table is kept and listed like an aggregate, and is referred to in the same places. */
const ENDS: DefName[] = ['BoundedContextEntity', 'ServiceEntity', 'ExternalSystemEntity'];
const ALSO: Record<string, DefName[]> = { 'DecisionRuleEntity.fromIds': ENDS, 'DecisionRuleEntity.toIds': ENDS, 'ModelFieldEntity.referenceAggregateId': ['CodeTableEntity'], 'UiMenuItemEntity.aggregateId': ['CodeTableEntity'] };

/** What a reference may point at; empty when its name does not say. `from`: the type that has the field. */
export function targetsOf(field: string, from: DefName): DefName[] {
  return [...named(field, from), ...(ALSO[`${from}.${field}`] ?? [])];
}
function named(field: string, from: DefName): DefName[] {
  const base = field.replace(/Ids?$/, '');
  const words = (base[0].toUpperCase() + base.slice(1)).match(/[A-Z][a-z0-9]*|[A-Z]+(?![a-z])/g) ?? [];
  const names = Object.keys(DEFS).filter((d) => d.endsWith('Entity') && DEFS[d].properties?.id);
  for (let i = 0; i < words.length; i++) {
    const word = words.slice(i).join('');
    if (ALIAS[word]) return ALIAS[word];
    if (ROLE.has(word)) return [];
    if (!SHARED.has(word) && names.includes(`${word}Entity`)) return [`${word}Entity`];
    const ending = names.filter((d) => d.endsWith(`${word}Entity`));
    if (ending.length) return ending.includes(from) ? [from] : ending;
  }
  return [];
}

/** An element or a nested piece with an id, and where it is. */
export interface Located { def: DefName; id: string; name: string; type: TypeName; rootId: string; path: Path; owner?: string }

const label = (e: Record<string, unknown>) => String(e.name || e.title || e.label || e.text || e.id);

function* walk(def: DefName, value: Record<string, unknown>, at: Omit<Located, 'def' | 'id' | 'name'>): Generator<Located> {
  if (typeof value.id === 'string') yield { ...at, def, id: value.id, name: label(value) };
  const owner = value.id ? label(value) : at.owner;
  for (const f of fieldsOf(def)) {
    const v = value[f.name];
    if (!v || !f.of) continue;
    const items = f.kind === 'list' ? (v as Record<string, unknown>[]) : [v as Record<string, unknown>];
    for (const [i, item] of items.entries())
      if (item && typeof item === 'object')
        yield* walk(f.of, item, { ...at, owner, path: [...at.path, f.name, ...(f.kind === 'list' ? [typeof item.id === 'string' ? item.id : i] : [])] });
  }
}

/** Everything in the model that has an id, nested pieces included. */
export function* everything(store: ModelStore): Generator<Located> {
  for (const type of ROOT_TYPES) {
    const def = rootDef(type)!;
    for (const e of store.all(type)) yield* walk(def, e, { type, rootId: e.id, path: [] });
  }
}

export function locate(store: ModelStore, id: string): Located | undefined {
  // an element of its own wins over a piece nested in another with the same id
  for (const type of ROOT_TYPES) {
    const e = store.get(type, id);
    if (e) return { def: rootDef(type)!, id, name: label(e), type, rootId: id, path: [] };
  }
  for (const found of everything(store)) if (found.id === id) return found;
  return undefined;
}

/** What a reference can be set to, by name. A step or a field is looked for in the same element first. */
export function candidates(all: Located[], field: string, from: DefName, rootId?: string): Located[] {
  const targets = targetsOf(field, from);
  const fit = targets.length ? all.filter((x) => targets.includes(x.def)) : all;
  const own = targets.includes(from) ? fit.filter((x) => x.rootId === rootId && x.path.length) : [];
  return [...(own.length ? own : fit)].sort((a, b) => a.name.localeCompare(b.name));
}

/** Who points at an element: what stops deleting it. */
export function referencesTo(store: ModelStore, id: string): Located[] {
  const found: Located[] = [];
  const points = (def: DefName, value: Record<string, unknown>): boolean => fieldsOf(def).some((f) => {
    const v = value[f.name];
    if (!v) return false;
    if (f.kind === 'ref') return v === id;
    if (f.kind === 'refs') return (v as string[]).includes(id);
    if (f.kind === 'object') return points(f.of!, v as Record<string, unknown>);
    if (f.kind === 'list') return (v as Record<string, unknown>[]).some((item) => item && points(f.of!, item));
    return false;
  });
  for (const type of ROOT_TYPES)
    for (const e of store.all(type))
      if (e.id !== id && points(rootDef(type)!, e)) found.push({ def: rootDef(type)!, id: e.id, name: label(e), type, rootId: e.id, path: [] });
  return found;
}

/** Whether a value is what the field takes. */
export function fits(field: Field, value: unknown): boolean {
  if (value === null || value === undefined) return true;
  const texts = (v: unknown) => Array.isArray(v) && v.every((x) => typeof x === 'string');
  const isObject = (v: unknown): v is Record<string, unknown> => !!v && typeof v === 'object' && !Array.isArray(v);
  const piece = (v: unknown): boolean => isObject(v) && Object.entries(v).every(([k, x]) => {
    const inner = fieldsOf(field.of!).find((f) => f.name === k);
    return !!inner && fits(inner, x);
  });
  switch (field.kind) {
    case 'text': case 'ref': return typeof value === 'string';
    case 'bool': return typeof value === 'boolean';
    case 'int': return Number.isSafeInteger(value);
    case 'number': return typeof value === 'number' && Number.isFinite(value);
    case 'enum': return field.values!.includes(value as string);
    case 'texts': case 'refs': return texts(value);
    case 'grid': return Array.isArray(value) && value.every(texts);
    case 'map': return isObject(value) && Object.values(value).every((v) => typeof v === 'string');
    case 'object': return piece(value);
    case 'list': return Array.isArray(value) && value.every(piece);
  }
}

/** The value at a path, following ids and positions alike. */
export function valueAt(element: Element | undefined, path: Path): unknown {
  let value: unknown = element;
  for (const step of path) {
    if (Array.isArray(value)) value = value[indexOf(value, step)];
    else if (value && typeof value === 'object') value = (value as Record<string, unknown>)[step];
    else return undefined;
  }
  return value;
}

export const indexOf = (list: unknown[], step: string | number): number =>
  (typeof step === 'number' ? step : list.findIndex((x) => (x as { id?: string })?.id === step));

/** What an element says that the model does not understand: the generator would drop it in silence. */
export function unknowns(type: TypeName, element: Element): string[] {
  const found: string[] = [];
  const visit = (def: DefName, value: Record<string, unknown>) => {
    for (const [name, v] of Object.entries(value)) {
      const f = fieldsOf(def).find((x) => x.name === name);
      if (!f) found.push(`${def}.${name}`);
      else if (f.kind === 'object' && v && typeof v === 'object') visit(f.of!, v as Record<string, unknown>);
      else if (f.kind === 'list' && Array.isArray(v)) v.forEach((item) => visit(f.of!, item as Record<string, unknown>));
      else if (!fits(f, v)) found.push(`${def}.${name} = ${JSON.stringify(v)}`);
    }
  };
  const def = rootDef(type);
  if (def) visit(def, element);
  return found;
}
