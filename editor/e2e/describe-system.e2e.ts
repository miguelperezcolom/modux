/**
 * A whole system described from nothing, using only the editor. The system is an existing one
 * (`sample/biblioteca`), so at the end there is something to compare with: every element, every
 * field and every reference must be the same. The result is left in `e2e/.out/<system>`.
 */
import { join } from 'node:path';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, SAMPLES, readSystem } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

const LIBRARY = readSystem(join(SAMPLES, 'biblioteca/.modux'));

it('the library, through the catalog and the panel', async () => {
  const editor = await browsing.open({ width: 1600, height: 1000 });
  try {
    await editor.complete(LIBRARY);
    expect(await editor.expectSame(LIBRARY)).toEqual([]);
  } finally { await editor.leave('library-filled'); }
});
