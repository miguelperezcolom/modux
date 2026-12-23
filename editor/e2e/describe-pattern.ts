/**
 * One of the systems of `sample/patterns`, described from nothing through the catalog and the panel.
 * Each has its own file because the runner works on several files at once.
 */
import { join } from 'node:path';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing, SAMPLES, readSystem } from './editor.js';

export function describePattern(name: string): void {
  let browsing: Browsing;
  beforeAll(async () => { browsing = await Browsing.start(); });
  afterAll(async () => { await browsing?.stop(); });

  it(`${name}, through the catalog and the panel`, async () => {
    const system = readSystem(join(SAMPLES, 'patterns', name, 'model-driven-store.yaml'));
    const editor = await browsing.open({ width: 1600, height: 1000 });
    try {
      await editor.complete(system);
      expect(await editor.expectSame(system)).toEqual([]);
    } finally { await editor.leave(`${name}-filled`); }
  });
}
