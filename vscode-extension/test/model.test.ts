import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import * as os from 'node:os';
import * as path from 'node:path';
import { afterEach, beforeEach, test } from 'node:test';
import * as maven from '../src/maven.ts';
import { catalogFor, codeOf, createModel, createView, defaultPackage, elementOf, elementsOf, isCatalog, kind, locate, problemsOf, readReport, validPackage, viewFor, viewsOf } from '../src/model.ts';
import { Session, type Ide } from '../src/session.ts';

let dir: string;
const at = (...parts: string[]) => path.join(dir, ...parts);
const write = (file: string, content = '') => { fs.mkdirSync(path.dirname(at(file)), { recursive: true }); fs.writeFileSync(at(file), content); return at(file); };
beforeEach(() => { dir = fs.realpathSync(fs.mkdtempSync(path.join(os.tmpdir(), 'modux-vscode-'))); });
afterEach(() => fs.rmSync(dir, { recursive: true, force: true }));

const model = () => createModel(dir, { name: 'Tool library', packageName: 'com.acme.tools', maven: true, format: false, version: '1.2.3' });
function session(view: string, trustedRoot: () => string | undefined = () => dir) {
  const told: unknown[][] = [], tell = (name: string) => (...args: unknown[]) => { told.push([name, ...args]); };
  const ide = Object.fromEntries(['modified', 'openView', 'openCode', 'openPage', 'run', 'evolve', 'check', 'changes'].map((name) => [name, tell(name)])) as unknown as Ide;
  ide.trustedRoot = trustedRoot;
  return { session: new Session(view, ide), told };
}

test('a new model can be checked and run, and what was there is kept', () => {
  write('pom.xml', 'mine');
  createModel(dir, { name: 'Tool "library"', packageName: 'com.acme.tools', maven: true, format: true, version: '1.2.3' });
  assert.equal(fs.readFileSync(at('.modux/projects/tool-library.yaml'), 'utf8'), 'id: "tool-library"\nname: "Tool \\"library\\""\npackageName: com.acme.tools\noutputPath: generated\n');
  assert.equal(fs.readFileSync(at('pom.xml'), 'utf8'), 'mine');
  assert.match(fs.readFileSync(at('.mvn/jvm.config'), 'utf8'), /javac\.api=ALL-UNNAMED/);
  assert.throws(model, /already/);
  assert.equal(defaultPackage('Tool library'), 'com.example.toollibrary');
  assert.equal(defaultPackage('class'), 'com.example.appclass');
  assert.deepEqual(['a.b', 'a..b', 'a.new', '1a', 'a;b'].map(validPackage), [true, false, false, false, false]);
});

test('the pom asks for the Maven plugin of this version', () => {
  model();
  const pom = fs.readFileSync(at('pom.xml'), 'utf8');
  assert.match(pom, /<groupId>com\.acme<\/groupId>\s*<artifactId>tool-library</);
  assert.match(pom, /modux-maven-plugin<\/artifactId>\s*<version>1\.2\.3</);
});

test('a folder called modux is a model only with one inside', () => {
  fs.mkdirSync(at('modux'));
  assert.equal(isCatalog(at('modux')), false);
  write('.modux/projects/p.yaml'); write('docs/a/x.modux-view.yaml');
  assert.equal(catalogFor(at('docs/a/x.modux-view.yaml')), at('.modux'));
  write('modux/projects/p.yaml');
  assert.equal(catalogFor(at('docs')), at('modux'));
});

test('views are created beside the model, and those of others are not listed', () => {
  model();
  const created = createView(dir, 'views/sales/Overview of it');
  assert.equal(created, at('views/sales/overview-of-it.modux-view.yaml'));
  assert.match(fs.readFileSync(created, 'utf8'), /name: "Overview of it"\nmemberIds: \[\]/);
  assert.throws(() => createView(dir, 'views/sales/Overview of it'), /exists/);
  for (const bad of ['../x', '/x', 'a//b', 'target/x', '.modux/x', 'a:b', '']) assert.throws(() => createView(dir, bad), /relative|beside/, bad);
  write('generated/a.modux-view.yaml'); write('other/.modux/projects/o.yaml'); write('other/b.modux-view.yaml');
  assert.deepEqual(viewsOf(dir), [created]);
});

test('the page reads and writes the model, and nothing outside it', () => {
  model();
  const { session: s, told } = session(createView(dir, 'views/One'));
  assert.deepEqual(s.handle({ op: 'listDirs', path: '' }), ['projects']);
  assert.equal(s.handle({ op: 'flush', writes: [{ path: 'useCases/lend.yaml', content: 'id: lend\nname: Lend\n' }], deletes: [] }), 1);
  assert.deepEqual(s.handle({ op: 'list', path: 'useCases' }), ['lend.yaml']);
  assert.equal(s.foreign(at('.modux/useCases/lend.yaml')), false);
  write('.modux/useCases/lend.yaml', 'id: lend\nname: Other\n');
  assert.equal(s.foreign(at('.modux/useCases/lend.yaml')), true);
  write('.modux/useCases/lend.yaml', 'id: lend\nname: Lend\n');
  assert.equal(s.foreign(at('.modux/useCases/lend.yaml')), true, 'going back to what we wrote is a change too');
  assert.throws(() => s.handle({ op: 'read', path: '../pom.xml' }), /outside/);
  assert.throws(() => s.handle({ op: 'flush', writes: [{ path: 'a.yaml', content: '' }, { path: '../../x', content: '' }], deletes: [] }), /outside/);
  assert.equal(fs.existsSync(at('.modux/a.yaml')), false, 'nothing is written when one of them cannot be');
  assert.throws(() => s.handle({ op: 'read', path: 'x', root: '/etc' }), /no such project/);
  assert.throws(() => s.handle({ op: 'openView', path: '/etc/x.modux-view.yaml' }), /not a view/);
  assert.equal(s.handle({ op: 'viewFile' }), 'views/one.modux-view.yaml');
  s.handle({ op: 'createView', viewId: 'v', name: 'Two', memberIds: ['lend'] });
  assert.deepEqual(told.at(-1), ['openView', at('views/two.modux-view.yaml')]);
  assert.equal((s.handle({ op: 'listViews' }) as unknown[]).length, 2);
  assert.throws(() => s.handle({ op: 'nothing' }), /unknown op/);
});

test('Evolve checks trust at launch even without the capability query', () => {
  model();
  let workspace: string | undefined;
  const { session: s, told } = session(createView(dir, 'One'), () => workspace);
  const ask = { op: 'evolve', level: 'COORDINATED' };
  assert.throws(() => s.handle(ask), /trusted/);
  assert.equal(s.handle({ op: 'canEvolve' }), false);
  workspace = dir;
  assert.equal(s.handle({ op: 'canEvolve' }), true);
  workspace = at('.modux');
  assert.throws(() => s.handle(ask), /trusted/);
  workspace = dir;
  for (const level of [undefined, null, false, 1, [], ['LOCAL'], 'critical', 'LOCAL extra'])
    assert.throws(() => s.handle({ ...ask, level }), /level/);
  assert.throws(() => s.handle({ ...ask, root: 'other' }), /level/);
  assert.deepEqual(told, []);
  assert.equal(s.handle(ask), null);
  assert.deepEqual(told, [['evolve', at('.modux'), 'COORDINATED']]);
  fs.unlinkSync(at('pom.xml'));
  assert.equal(s.handle({ op: 'canEvolve' }), false);
  assert.throws(() => s.handle(ask), /trusted/);
});

test('unsaved edits in the selected module block Evolve, even in another view', () => {
  const root = at('shop');
  assert.equal(maven.unsaved(root, [at('shop-old/api.yaml'), at('other/file.java')]), false);
  for (const file of ['pom.xml', '.modux/requirements/r.yaml', 'views/cart.modux-view.yaml', 'src/main/java/Cart.java'])
    assert.equal(maven.unsaved(root, [at('other/notes'), at('shop', file)]), true);
});

test('Evolve uses the selected module, risk and catalog without deploying', () => {
  for (const catalog of ['.modux', 'modux']) {
    for (const risk of ['LOCAL', 'COORDINATED', 'CRITICAL'] as const) {
      assert.deepEqual(maven.evolve(at(catalog), risk), {
        command: 'mvn', dir, args: ['-B', '-N', 'modux:evolve', `-Dmodux.evolve.level=${risk}`, `-Dmodux.modelPath=${catalog}`],
      });
    }
  }
  assert.throws(() => maven.evolve(at('other'), 'LOCAL'), /model/);
  const wrapper = write(process.platform === 'win32' ? 'mvnw.cmd' : 'mvnw');
  assert.equal(maven.evolve(at('modux'), 'CRITICAL').command, wrapper);
});

test('Evolve checks the resolved module and POM', { skip: process.platform === 'win32' }, () => {
  const workspace = at('shop'), catalog = at('shop/.modux');
  write('shop/.modux/projects/p.yaml');
  fs.symlinkSync(write('other/pom.xml'), at('shop/pom.xml'));
  assert.equal(maven.canEvolve(catalog, workspace), false);
  fs.unlinkSync(at('shop/pom.xml'));
  write('shop/pom.xml');
  assert.equal(maven.canEvolve(catalog, workspace), true);
  fs.symlinkSync(write('other/mvnw'), at('shop/mvnw'));
  assert.equal(maven.canEvolve(catalog, workspace), false);
});

test('what to show waits for the page', () => {
  model();
  const { session: s } = session(createView(dir, 'One'));
  assert.equal(s.show('lend'), false);
  assert.equal(s.handle({ op: 'ready' }), 'lend');
  assert.equal(s.show('lend'), true);
  assert.equal(s.handle({ op: 'ready' }), null);
});

test('another project is found beside this one, and only read', () => {
  write('shop/.modux/projects/s.yaml', 'id: s\nname: S\n'); write('stock/modux/projects/t.yaml', 'id: t\nname: T\n');
  const catalog = at('shop/.modux');
  assert.equal(locate(catalog, 'git@github.com:acme/stock.git'), at('stock/modux'));
  assert.equal(locate(catalog, undefined, '../../stock'), at('stock/modux'));
  assert.equal(locate(catalog, 'https://x/none.git'), undefined);
  const { session: s } = session(createView(at('shop'), 'One'));
  const root = s.handle({ op: 'resolveProject', gitUrl: 'https://x/stock' });
  assert.deepEqual(s.handle({ op: 'list', path: 'projects', root }), ['t.yaml']);
});

test('elements are called by their title, and go to a view that has them', () => {
  model();
  const file = write('.modux/functionalAnalyses/fa.yaml', 'id: fa-1\nname: x\ntitle: "How \\"it\\" works" \nsteps:\n  - id: inside\n    name: no\n');
  assert.deepEqual(elementOf(file), { id: 'fa-1', name: 'How "it" works', code: 'x', type: 'functionalAnalyses', file });
  assert.deepEqual(['useCases', 'functionalAnalyses', 'policies', 'hlas', 'apis', 'classes'].map(kind), ['Use case', 'Functional analysis', 'Policy', 'HLA', 'API', 'Class']);
  assert.equal(viewFor(elementOf(file)!), undefined);
  const a = createView(dir, 'a', { members: ['fa-10'] }), b = createView(dir, 'b', { members: ['fa-1'] });
  assert.equal(viewFor(elementOf(file)!), b);
  assert.equal(viewFor(elementOf(write('.modux/useCases/u.yaml', 'id: u\nname: U'))!, new Set([b])), b);
  assert.ok(a);
});

test('an element goes to its classes, and a class to its element', () => {
  model();
  write('.modux/useCases/lend.yaml', 'id: lend\nname: LendTool\n'); write('.modux/aggregates/loan.yaml', 'id: loan\nname: Loan\n'); write('.modux/models/loan.yaml', 'id: loan-m\nname: Loan\n');
  const base = 'generated/lending/src/main/java/com/acme/tools';
  write('generated/lending/pom.xml'); write('generated/.modux/generated-manifest.json');
  const uc = write(`${base}/application/usecases/lendtool/LendToolUseCase.java`), hook = write(`${base}/application/usecases/lendtool/LendToolHook.java`);
  const out = write(`${base}/application/out/LoanRepository.java`), loan = write(`${base}/domain/aggregates/loan/Loan.java`);
  const mine = write('generated/lending-custom/src/main/java/com/acme/tools/custom/DefaultLendToolHook.java');
  write('generated/lending/target/gen/LoanRow.java'); write(`${base}/Loaned.java`);
  assert.deepEqual(codeOf(elementOf(at('.modux/useCases/lend.yaml'))!), [uc, mine, hook]);
  assert.deepEqual(codeOf(elementOf(at('.modux/aggregates/loan.yaml'))!), [loan, out]);
  assert.deepEqual(elementsOf(mine).map((e) => e.id), ['lend']);
  assert.deepEqual(elementsOf(out).map((e) => e.id), ['loan']);
  assert.deepEqual(elementsOf(at(`${base}/Loaned.java`)), []);
});

test('findings are listed on the file of their element', () => {
  model();
  const file = write('.modux/aggregates/loan.yaml', 'id: loan\nname: Loan\noperations:\n  - id: op-1\n    name: lend\n');
  const report = readReport(JSON.stringify({ findings: [
    { severity: 'ERROR', ruleId: 'r', message: 'wrong', elementId: 'op-1', elementName: 'lend' }, { severity: 'ERROR', ruleId: 'r', message: 'wrong', elementId: 'op-1', elementName: 'lend' },
    { severity: 'WARNING', ruleId: 'q', message: 'odd', elementId: 'gone' }, { severity: 'INFO', ruleId: 'i', message: 'advice' }] }))!;
  assert.deepEqual(problemsOf(at('.modux'), report), [
    { file, text: 'lend: wrong', rule: 'r', error: true }, { file: at('.modux/projects/tool-library.yaml'), text: 'gone: odd', rule: 'q', error: false }]);
  for (const bad of ['', '[]', 'null', '{"findings":[{"severity":"BAD","message":"","ruleId":""}]}']) assert.equal(readReport(bad), undefined);
});

test('what the model names does not become part of a command', () => {
  assert.deepEqual(maven.deploy(dir, { name: 'pre-1' }).args.slice(-1), ['-Dmodux.env=pre-1']);
  for (const bad of ['a b', '$(x)', "'", '-x', '']) assert.throws(() => maven.deploy(dir, { name: bad }), /not a valid name/);
  assert.throws(() => maven.changes(dir, '1;x'), /not a valid name/);
});

test('the page of a view goes next to it, and the browser is asked to show it', () => {
  model();
  const view = createView(dir, 'views/Payments'), { session: one, told } = session(view), page = view.replace(/\.yaml$/, '.html');
  assert.equal(one.handle({ op: 'writeViewPage', content: '<p>1' }), true);
  one.handle({ op: 'writeViewPage', content: '<p>2' });
  assert.equal(fs.readFileSync(page, 'utf8'), '<p>2');
  assert.deepEqual(told, [['openPage', page], ['openPage', page]]);
  assert.deepEqual(viewsOf(dir), [view]);
});
