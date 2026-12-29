/**
 * Opt-in integration test. Start in editor/ with JDK 21, Maven, Chrome and the plugin installed.
 * Use a disposable copy of the visual greetings example. The Chrome harness replaces only the
 * native launch boundary. Maven and the tests of the generated service run for real.
 */
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createServer } from 'vite';
import { chromium } from 'playwright-core';
import { parse, stringify } from 'yaml';

const sample = join(import.meta.dirname, '../sample/visual/greetings');
const read = file => readFileSync(file, 'utf8');
const pom = read(join(sample, 'pom.xml'));
const version = process.env.MODUX_TEST_VERSION ?? pom.match(/<artifactId>modux-maven-plugin<\/artifactId>\s*<version>([^<]+)/)?.[1];
assert.ok(version && /^[0-9]+[.][0-9]+[.][0-9]+(?:-[a-zA-Z0-9.-]+)?$/.test(version));
const root = mkdtempSync(join(tmpdir(), 'modux evolution '));
const model = join(root, '.modux');
const criterion = 'Include the supplied name in the greeting';

async function exerciseEditor() {
  const files = {};
  const initial = join(sample, '.modux');
  for (const dir of readdirSync(initial, { withFileTypes:true }).filter(d => d.isDirectory())) {
    for (const file of readdirSync(join(initial, dir.name))) {
      const row = parse(read(join(initial, dir.name, file)));
      if (row.id === 'req-1798317206404') Object.assign(row, { criterion:'Return a greeting', code:'R7' });
      if (row.name === 'Greet') Object.assign(row, {
        description:'R7 Return a greeting', exposedAsRest:true,
        scenarios:[{ id:'happy', name:'Named greeting', requirementIds:['req-1798317206404'],
          when:{name:'Alice'}, result:{greeting:'Hello, Alice'} }],
      });
      files[dir.name+'/'+file] = stringify(row);
    }
  }
  files['hlas/h.yaml'] = stringify({ id:'h', name:'Greeting design', projectId:'greetings',
    analysisIds:['functional-analysis-1798317206165'] });
  const server = await createServer({ root:import.meta.dirname, server:{ host:'127.0.0.1', port:0 }, logLevel:'error' });
  let browser;
  try {
    await server.listen();
    browser = await chromium.launch({ channel:'chrome', timeout:15000 });
    const page = await browser.newPage({ viewport:{ width:1140, height:940 }, locale:'en' });
    page.setDefaultTimeout(15000);
    await page.goto(server.resolvedUrls.local[0]+'archi-plugin-harness.html');
    await page.evaluate(f => localStorage.setItem('archi-harness-catalog', JSON.stringify(f)), files);
    await page.reload();
    await page.locator('archi-shell .palette').waitFor();
    await page.evaluate(() => {
      const bridge = window.moduxBridge;
      window.moduxBridge = async r => {
        if (r.op === 'canEvolve') return true;
        if (r.op === 'evolve') return sessionStorage.setItem('launch', JSON.stringify(r));
        return bridge(r);
      };
    });
    const press = name => page.getByRole('button', { name, exact:true }).click();
    await press('Evolve');
    const dialog = page.locator('modux-evolve dialog');
    const field = name => dialog.locator('[name="'+name+'"]');
    await field('target').selectOption('req-1798317206404');
    await field('goal').fill('Return the name in the greeting');
    await press('Analyze');
    await field('edit').fill(criterion);
    await dialog.locator('summary').last().click();
    await field('name').fill('Use a local greeting template');
    await field('decision').fill('Keep the greeting in one mapping');
    await field('rationale').fill('No remote dependency is required');
    await press('Preview');
    assert.ok((await dialog.locator('article').innerText()).includes('R7 '+criterion));
    await press('Apply, save and verify · CRITICAL');
    await page.waitForFunction(() => sessionStorage.getItem('launch'));
    const [saved, request] = await page.evaluate(() => [
      JSON.parse(localStorage.getItem('archi-harness-catalog')), JSON.parse(sessionStorage.getItem('launch')),
    ]);
    assert.deepEqual(request, { op:'evolve', level:'CRITICAL' });
    for (const [path, content] of Object.entries(saved)) {
      assert.ok(Object.hasOwn(files, path) || /^decisions\/item-[a-f0-9-]+\.yaml$/.test(path));
      assert.match(path, /^[a-zA-Z]+\/[a-zA-Z0-9-]+\.yaml$/);
      mkdirSync(join(model, path.split('/')[0]), { recursive:true });
      writeFileSync(join(model, path), content);
    }
  } finally {
    await browser?.close();
    await server.close();
  }
}

function maven(goal, ...args) {
  const result = spawnSync('mvn', ['-B', '-N', 'io.mateu.modux:modux-maven-plugin:'+version+':'+goal, ...args],
    { cwd:root, stdio:'inherit', timeout:600_000 });
  if (result.error) throw result.error;
  assert.equal(result.signal, null);
  return result.status;
}

const seen = new Set();
function run(level, expected, step, status) {
  const exit = maven('evolve', '-Dmodux.evolve.level='+level);
  const report = JSON.parse(read(join(root, 'target/modux-evolve.json')));
  assert.ok(report.runId && !seen.has(report.runId));
  seen.add(report.runId);
  assert.equal(report.level, level);
  assert.equal(report.status, expected);
  assert.equal(report.steps.find(s => s.name === step)?.status, status);
  assert.equal(exit === 0, expected === 'PASSED');
}

try {
  writeFileSync(join(root, 'pom.xml'), pom);
  console.log('Preparing the review in Chrome');
  await exerciseEditor();
  console.log('Running Maven on the saved review');
  // Only this disposable fixture creates its own baseline. A real release needs separate approval.
  run('LOCAL', 'PASSED', 'tests', 'SKIPPED');
  assert.equal(maven('changes', '-Dmodux.changes.release=synthetic-v1'), 0);
  run('CRITICAL', 'PASSED', 'tests', 'PASSED');
  assert.ok(read(join(root,'generated/docs/openapi/Greetings.openapi.yaml')).includes(criterion));
  assert.ok(read(join(root,'docs/af/hello-world.md')).includes(criterion));
  assert.match(read(join(root,'docs/adr/use-a-local-greeting-template.md')), /Proposed/);
  for (const path of ['docs/hla/greeting-design.togaf.html', 'docs/arc42/architecture.md', 'HLA.generated.md'])
    assert.ok(read(join(root,path)).length > 0);

  const useCase = join(model, 'useCases/uc-1798317206616.yaml');
  const original = read(useCase);
  writeFileSync(useCase, original+'\nrestPath: /greet-v2\n');
  run('CRITICAL', 'BLOCKED', 'changes', 'BLOCKED');
  assert.match(read(join(root,'generated/docs/changes.md')), /greet-v2/);
  writeFileSync(useCase, original);
  const mapping = join(model,'modelMappings/mapping-1798317233276.yaml');
  writeFileSync(mapping, read(mapping).replace('Hello, {name}', 'Wrong answer, {name}'));
  run('COORDINATED', 'FAILED', 'tests', 'FAILED');
  assert.match(read(join(root,'generated/docs/tests.md')), /Named greeting.*fails/);
  console.log('Evolution verified. The last two Maven failures were expected.');
} finally {
  rmSync(root, { recursive:true, force:true });
}
