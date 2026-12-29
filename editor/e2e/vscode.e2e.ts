/**
 * The page VS Code shows, with the extension's own answers over files on disk: only VS Code is missing.
 * The bundle comes from another origin and under the page's security policy, as it does there.
 */
import { mkdtempSync, readFileSync, readdirSync, realpathSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { chromium, type Browser } from 'playwright-core';
import { build } from 'vite';
import { afterAll, beforeAll, expect, it } from 'vitest';
import { createModel, createView } from '../../vscode-extension/src/model.js';
import { page as hostPage } from '../../vscode-extension/src/page.js';
import { Session, type Ide } from '../../vscode-extension/src/session.js';

let browser: Browser, dir: string, bundle: string;
beforeAll(async () => {
  dir = realpathSync(mkdtempSync(join(tmpdir(), 'modux-vscode-')));
  bundle = join(dir, 'bundle');
  await build({ root: join(import.meta.dirname, '..'), logLevel: 'error', build: { outDir: bundle, emptyOutDir: true } });
  browser = await chromium.launch(process.env.CHROME ? { executablePath: process.env.CHROME } : { channel: 'chrome' });
});
afterAll(async () => { await browser?.close(); rmSync(dir, { recursive: true, force: true }); });

it('draws over the files, saves them, and hears what others change', async () => {
  createModel(dir, { name: 'Tool library', packageName: 'com.acme.tools', maven: true, format: false, version: '1.0.0' });
  const view = createView(dir, 'Overview'), told: string[] = [], modified: boolean[] = [];
  const tell = (name: string) => () => { told.push(name); };
  const ide: Ide = { modified: (m) => { modified.push(m); }, openView: tell('openView'), openCode: tell('openCode'), openPage: tell('openPage'), run: tell('run'), check: tell('check'), changes: tell('changes'),
    trustedRoot: () => dir, evolve: (_catalog, risk) => told.push('evolve ' + risk) };
  const session = new Session(view, ide);

  const page = await browser.newPage({ viewport: { width: 1500, height: 950 } }), errors: string[] = [];
  page.setDefaultTimeout(5000);
  page.on('pageerror', (e) => errors.push(e.message));
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
  await page.route('http://bundle.test/**', (route) => route.fulfill({ path: join(bundle, new URL(route.request().url()).pathname), contentType: 'text/javascript', headers: { 'access-control-allow-origin': '*' } }));
  await page.route('http://webview.test/', (route) => route.fulfill({ contentType: 'text/html', body: hostPage({ script: 'http://bundle.test/modux-editor.js', source: 'http://bundle.test', nonce: 'abc', language: 'en' }) }));
  await page.exposeFunction('toHost', ({ ask, request }: { ask?: number; request?: { op: string } }) => {
    if (!ask) return null;
    try { return { answer: ask, value: session.handle(request!) ?? null }; } catch (e) { return { answer: ask, error: (e as Error).message }; }
  });
  await page.addInitScript(() => {
    const w = window as unknown as { acquireVsCodeApi: unknown; toHost(m: unknown): Promise<unknown> };
    w.acquireVsCodeApi = () => ({ postMessage: async (m: unknown) => { const answer = await w.toHost(m); if (answer) window.postMessage(answer, '*'); } });
  });
  const call = (name: string, ...args: unknown[]) => page.evaluate(([n, a]) => window.postMessage({ call: n, args: a, id: 1 }, '*'), [name, args] as const);
  await page.goto('http://webview.test/');
  await page.locator('archi-shell .palette').waitFor();

  await page.locator('select.newany').selectOption('functionalAnalyses');
  const name = page.locator('archi-shell .props .form input').first();
  await name.fill('Lending'); await name.press('Enter');
  await call('__moduxSave');
  const saved = join(dir, '.modux/functionalAnalyses');
  await expect.poll(() => { try { return readdirSync(saved).length; } catch { return 0; } }).toBe(1);
  const file = join(saved, readdirSync(saved)[0]);
  await expect.poll(() => readFileSync(file, 'utf8')).toContain('Lending');
  await expect.poll(() => modified.at(-1)).toBe(false);
  expect(modified[0]).toBe(true);
  expect(session.foreign(file)).toBe(false);

  writeFileSync(file, readFileSync(file, 'utf8').replace('Lending', 'Lending tools'));
  expect(session.foreign(file)).toBe(true);
  await call('__moduxReload');
  const row = page.locator('archi-shell .tree .row[data-id]', { hasText: 'Lending tools' }).first();
  await row.waitFor();

  // VS Code keeps Ctrl+Z for the document: the page undoes what is typed in a field by itself
  const find = page.locator('archi-shell input[placeholder^="Find by name"]').first();
  await find.click(); await page.keyboard.type('abc');
  await find.press('Control+z'); expect(await find.inputValue()).not.toBe('abc'); // how much it takes back is the browser's business
  await find.press('Control+Shift+z'); expect(await find.inputValue()).toBe('abc');
  await find.fill('');

  const invoke = (request: { op: string; level?: string }) => page.evaluate((r) =>
    (window as unknown as { moduxBridge(req: typeof r): Promise<unknown> }).moduxBridge(r), request);
  expect(await invoke({ op: 'canEvolve' })).toBe(true);
  expect(await invoke({ op: 'evolve', level: 'COORDINATED' })).toBeNull();
  expect(told).toContain('evolve COORDINATED');

  await page.getByRole('button', { name: 'Check', exact: true }).first().click();
  await expect.poll(() => told).toContain('check');
  await call('__moduxFindings', { findings: [{ severity: 'WARNING', ruleId: 'r', message: 'It lacks a sentence' }] });
  await page.getByText('It lacks a sentence').waitFor();
  expect(errors).toEqual([]);
});
