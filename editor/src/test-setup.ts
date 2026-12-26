/**
 * Whatever a test makes the editor write must be something the model understands: the generator
 * drops what it does not know in silence, so a field with the wrong name looks fine until the code
 * comes out without it. What the test itself put there does not count.
 */
import { afterEach, expect } from 'vitest';
import { unknowns } from './store/schema.js';
import { ModelStore } from './store/store.js';

/** Only for the drawing: the generator has no such thing, on purpose. */
const DRAWING_ONLY = ['BoundedContextEntity.parentSystemId'];

const written = new Set<string>();
const put = ModelStore.prototype.put;
ModelStore.prototype.put = function (type, element) {
  const given = new Set(this.all(type).flatMap((e) => unknowns(type, e)));
  const stored = put.call(this, type, element);
  // a test that fills the store by hand is not the editor writing
  if (!/\/src\/store\/(commands|scaffold|spec|legacy)/.test(new Error().stack ?? '')) return stored;
  for (const u of unknowns(type, stored)) if (!given.has(u) && !DRAWING_ONLY.includes(u)) written.add(u);
  return stored;
};

afterEach(() => {
  const found = [...written];
  written.clear();
  expect(found, 'fields the model does not have').toEqual([]);
});
