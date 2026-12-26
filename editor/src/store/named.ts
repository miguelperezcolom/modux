/** What a value of the model refers to: an id nearly always, but events and read models are also said by name. */
import type { ModelStore } from './store.js';

const EVENTS = ['domainEvents', 'integrationEvents', 'applicationEvents'];
/** The fields that say a name, and where to look for it. `emits` takes several, with commas. */
const BY_NAME: Record<string, string[]> = {
  emits: EVENTS, triggerEvent: EVENTS, eventName: EVENTS, completionEventName: EVENTS, emittedEventName: EVENTS, onCompletionEventName: EVENTS,
  readModelName: ['readModels'],
};

/** For the field of an element: the ids of what its text names. As in what the canvas draws, upper case does not matter. */
export function namedIn(store: ModelStore): (field: string, text: string) => string[] {
  const ids = new Map<string, Map<string, string>>();
  const of = (type: string) => {
    let names = ids.get(type);
    if (!names) ids.set(type, names = new Map(store.all(type).map((e) => [String(e.name ?? '').toLowerCase(), e.id])));
    return names;
  };
  return (field, text) => (BY_NAME[field] ?? []).length === 0 ? [] : text.split(',').flatMap((part) => {
    const name = part.trim().toLowerCase();
    const type = name && BY_NAME[field].find((x) => of(x).has(name));
    return type ? [of(type).get(name)!] : [];
  });
}
