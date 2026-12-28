// The scenes of this episode that happen in IntelliJ, done by hand (ide/hand.mjs) in the IDE that ide/run.sh starts.
// Each begins where the one before ended: `before` is what is done off camera, `film` what is seen.
// `rule` and the ones after it start from the finished model (real/finished, drawn in the same editor by editor/e2e/tools.e2e.ts),
// without the rule that is written on camera.
import { cpSync, mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { click, move, drag, type, key, wait, x, editor } from '../../ide/hand.mjs';

const PROJECT = fileURLToPath(new URL('../../build/26-ide/tools/', import.meta.url)), FINISHED = fileURLToPath(new URL('real/finished/', import.meta.url));
const ROOT = { x: 133, y: 126 };
let e;
const open = async (view) => { e = await editor(view); await e.calibrate(); };
/** New → Modux … on the project's folder, as anybody does it. */
async function newFrom(menu) {
  await click(ROOT, { button: 3, seconds: 0.5 }); await wait(0.5);
  await move({ x: 195, y: 141 }, 0.25); await wait(0.45);
  await move({ x: 500, y: 143 }, 0.25);
  await click({ x: 540, y: menu === 'model' ? 442 : 474 }, { seconds: 0.45 });
}
async function newView(name) {
  await newFrom('view'); await wait(0.8);
  await type(name); await wait(0.25); await key('Return');
  await open(name.toLowerCase()); await wait(0.5);
}
const text = (t) => `e.textContent.trim() === ${JSON.stringify(t)}`;
const row = (name, kind) => e.find('.tree .row[data-id]', `e.textContent.includes(${JSON.stringify(name)}) && e.textContent.includes(${JSON.stringify(kind)})`, { fx: 0.35 });
const idOf = (name, kind) => e.js(`return all('.tree .row[data-id]').find((e) => e.textContent.includes(${JSON.stringify(name)}) && e.textContent.includes(${JSON.stringify(kind)}))?.dataset.id`);
const node = (id, at) => e.find(`modux-canvas g[data-node-id="${id}"] rect, modux-canvas g[data-node-id="${id}"] path, g[data-node-id="${id}"] rect, g[data-node-id="${id}"] path`, 'true', at);
const middle = async (dx, dy) => { const c = await e.find('modux-canvas'); return { x: c.x + dx, y: c.y + dy }; };
/** Nothing selected, so that the canvas has all the room. */
async function nothing() {
  if (!await e.js(`return all('.props').length`)) return;
  await click(await e.find('modux-canvas', 'true', { fx: 0.015, fy: 0.68 }), { seconds: 0.35 });
  await e.until(`!all('.props').length`);
}
async function drop(kind, name, to) {
  await nothing();
  await drag(await e.find('.palette .pitem', `e.querySelector('.lbl')?.textContent.trim() === ${JSON.stringify(kind)}`, { fx: 0.4 }), await to(), { seconds: 0.8 });
  await wait(0.5); await called(name);
}
/** All the drawing in sight. */
async function fit() { await nothing(); await click(await e.find('button', `e.textContent.trim() === '⤢'`), { seconds: 0.35 }); await wait(0.6); }
async function called(name) { await click(await e.find('.props .form input'), { seconds: 0.35 }); await key('ctrl+a'); await type(name); await key('Return'); await wait(0.3); }
async function put(label, value) { await click(await e.find('.props input', `e.getAttribute('aria-label') === ${JSON.stringify(label)}`), { seconds: 0.35 }); await type(value, 38); await key('Return'); await wait(0.35); }
async function connect(from, to) {
  await nothing();
  await click(await e.find('.toolbar button', `e.textContent.includes('Magic connector')`));
  await drag(await node(from, { dy: 12 }), await node(to, { dy: 12 }), { seconds: 0.8 });
  await wait(0.3);
  if (!await e.js(`return all('.menu').length`)) await key('Escape');
}
/** The shell notes down each prompt in shell.log: one more, and the command has ended. */
const prompts = async () => Number(await x('bash', '-c', 'wc -l < /work/shell.log 2>/dev/null || echo 0'));
async function command(line, fast = (f) => f()) {
  const before = await prompts();
  await type(line, 45); await wait(0.3); await key('Return');
  await fast(async () => { for (let i = 0; await prompts() === before; i++) { if (i > 400) throw new Error(`${line} did not end`); await wait(0.25); } });
}
async function file(name, { right = false, patience = 1.6 } = {}) {
  await key('ctrl+shift+n'); await wait(1.8); await type(name, 30); await wait(patience); await key(right ? 'shift+Return' : 'Return'); await wait(1.2);
}

const labelled = (sel, label, at) => e.find(sel, `e.getAttribute('aria-label') === ${JSON.stringify(label)}`, at);
const button = (words, where = 'button') => e.find(where, `e.textContent.trim().startsWith(${JSON.stringify(words)})`);
/** A new element of a type, by the list of all of them: the first letters choose it. */
async function another(kind) { await nothing(); await click(await e.find('select.newany')); await wait(0.35); await type(kind, 45); await wait(0.35); await key('Return'); await wait(0.6); }
async function entitled(board, name) { await click(await e.find(`${board} .title`), { seconds: 0.4 }); await key('ctrl+a'); await type(name, 35); await key('Return'); await wait(0.3); }
const tab = async (n = 1) => { for (let i = 0; i < n; i++) await click({ x: 520, y: 80 }, { button: 2, seconds: 0.2 }); };
const openView = (view) => async () => { await open(view); };
const DOMAIN = 'system/lending/lending';

export default {
  analysis: {
    before: async () => {   // an empty project, whatever was there
      await key('Escape'); await tab(4); for (const what of ['.modux', 'tools.modux-view.yaml', 'inside.modux-view.yaml', 'system']) rmSync(PROJECT + what, { recursive: true, force: true });
      cpSync(`${FINISHED}../what-they-ask.txt`, `${PROJECT}what-they-ask.txt`);
      mkdirSync(`${PROJECT}.modux/projects`, { recursive: true });   // what New → Modux Model writes
      writeFileSync(`${PROJECT}.modux/projects/tool-library.yaml`, 'id: tool-library\nname: Tool library\npackageName: com.example.tools\noutputPath: system\n');
      writeFileSync(`${PROJECT}tools.modux-view.yaml`, 'viewId: tools\nname: Tools\nmemberIds: []\ngeometry:\n  nodes: {}\n  edges: {}\n');
      await click(ROOT); await key('ctrl+alt+y'); await wait(5); await file('tools.modux-view.yaml'); await open('tools'); await wait(1); await file('what-they-ask.txt'); await wait(1);
    },
    async film() {
      await wait(0.8); await move({ x: 700, y: 330 }, 0.6); await wait(1.2);
      await click({ x: 1100, y: 470 }, { seconds: 0.4 }); await key('ctrl+Home'); await x('xdotool', 'key', '--delay', '45', ...Array(9).fill('Down')); await key('ctrl+shift+End'); await wait(0.7); await key('ctrl+c'); await wait(0.4);
      await click({ x: 512, y: 80 }, { seconds: 0.5 }); await open('tools');
      await another('functional'); await called('Tool library');
      await click(await e.find('.props input', `e.getAttribute('aria-label') === '+ new requirement: what it asks for'`), { seconds: 0.4 }); await wait(0.8); await key('ctrl+v');
      await e.until(`all('.tree .row[data-id]').filter((r) => r.textContent.includes('Requirement')).length >= 9`, 'nine requirements'); await wait(2.4);
    },
  },
  workshop: {
    before: openView('tools'),
    async film() {
      await another('workshop'); await entitled('modux-workshop', 'Lending a tool');
      await click(await labelled('modux-workshop textarea', 'New note'), { seconds: 0.4 });
      for (const note of ['Actor: Manager', '+ Command: Lend tool', '+ Aggregate: Tool', 'Aggregate: Loan', '+ Aggregate: Member', '+ Hotspot: Can a loan be extended?', 'Command: Return tool', 'Command: Repair tool', '+ Command: Retire tool']) {
        await type(note, 24); await key('Return'); await wait(0.15);
      }
      await wait(1.6);
    },
  },
  convert: {
    before: openView('tools'),
    async film() {
      await wait(0.4); await click(await button('Convert all', 'modux-workshop button')); await wait(2);
      await click(await button('to decision', 'modux-workshop button')); await wait(2);
      await click(await button('Close', 'modux-workshop button'), { seconds: 0.5 }); await wait(0.8);
    },
  },
  story: {
    before: openView('tools'),
    async film() {
      await another('stor'); await entitled('modux-story', 'A member takes a drill');
      for (const words of [['Member', 'asks for', 'tool', 'to the', 'Manager'], ['Manager', 'lends', 'tool', 'to the', 'Member'], ['Member', 'brings back', 'tool', 'to the', 'Manager'], ['Manager', 'returns', 'tool']]) {
        await click(await e.find('modux-story form input[name=who]'), { seconds: 0.3 });
        for (const [i, word] of words.entries()) { if (i) await key('Tab'); await type(word, 26); }
        await key('Return'); await wait(0.4);
      }
      for (const [n, name] of [[2, 'Lend'], [4, 'Return']]) { await click(await labelled('modux-story select', `What sentence ${n} is in the model`)); await wait(0.4); await type(name, 50); await wait(0.3); await key('Return'); await wait(0.5); }
      await wait(1.2);
    },
  },
  design: {
    before: async () => { await open('tools'); if (await e.js(`return all('modux-story .title').length`)) await click(await button('Close', 'modux-story button')); await fit(); await wait(0.5); },
    async film() {
      await drop('System', 'Tool library', () => middle(10, 60));
      const system = await idOf('Tool library', 'System'), in_ = (fx, fy) => () => node(system, { fx, fy });
      await click(await node(system, { dy: 12 }), { seconds: 0.4 }); await wait(0.5);
      const corner = () => e.js(`return all('g[data-node-id="${system}"] [data-resize]').map((k) => k.getBoundingClientRect()).map((b) => [b.x + b.width / 2, b.y + b.height / 2]).sort((p, q) => q[0] + q[1] - p[0] - p[1])[0]`);
      const k = e.on(...await corner()); await drag(k, { x: k.x + 300, y: k.y + 170 }, { seconds: 0.7 }); await fit();
      await connect(await idOf('Manager', 'Actor'), system); await fit();
      await drop('Context', 'Lending', in_(0.4, 0.6)); await fit();
      await drop('Service (deployment)', 'Lending', async () => { const p = await node(system, { fx: 0, fy: 0.55 }); return { x: p.x - 140, y: p.y }; }); await fit();
      await nothing(); await wait(1.2);
    },
  },
  rule: {
    // off camera: the fields, the operations and the screens
    before: async () => {
      await key('ctrl+s'); await wait(1); await tab(3); await wait(0.5);
      rmSync(`${PROJECT}.modux`, { recursive: true, force: true }); cpSync(FINISHED, PROJECT, { recursive: true });
      await click(ROOT); await key('ctrl+alt+y'); await wait(5); await file('inside.modux-view.yaml'); await open('inside'); await wait(1);
    },
    async film() {
      await wait(0.6); await click(await node('agg-member', { dy: 12 })); await wait(0.6);
      await click(await e.find('#new-invariant'), { seconds: 0.5 }); await type('No more than 3 tools', 38); await key('Return'); await wait(0.5);
      const [condition, message] = [0, 1].map((n) => () => e.find('.props [data-invariant="No more than 3 tools"] input', `e === all('.props [data-invariant="No more than 3 tools"] input')[${n}]`));
      await click(await condition(), { seconds: 0.4 }); await type('toolsOut <= 3', 45); await key('Return'); await wait(0.4);
      await click(await message(), { seconds: 0.4 }); await type('The member already has 3 tools', 38); await key('Return'); await wait(1.2); await key('ctrl+s'); await wait(0.6);
    },
  },
  validate: {
    before: async () => {
      await key('alt+F12'); await wait(3); await drag({ x: 1000, y: 688 }, { x: 1000, y: 330 }, { seconds: 0.3 }); await wait(0.5);
      await click({ x: 1200, y: 900 }); await command('cd /work/tools'); await command('clear'); await wait(0.5);
    },
    async film({ fast }) { await wait(0.3); await command('mvn modux:validate', fast); await wait(2); },
  },
  generate: {
    before: async () => { await command('clear'); },
    async film({ fast }) { await wait(0.3); await command('mvn modux:generate', fast); await wait(1.4); },
  },
  code: {
    before: async () => { await key('alt+F12'); await wait(0.6); await tab(3); await click(ROOT); await key('ctrl+alt+y'); await wait(6); await key('alt+1'); await wait(0.5); await key('ctrl+shift+n'); await wait(2); await type('Member.java', 30); await wait(5); await click({ x: 700, y: 144 }); await wait(2); await tab(2); await wait(0.5); },   // once before, so that the search offers it first
    async film() { await move({ x: 1700, y: 900 }, 0.3); await file('Member.java', { patience: 2.5 }); await wait(1); await find('already has 3 tools'); await wait(2.5); },
  },
  tests: {
    before: async () => { await key('Escape'); await tab(1); },
    async film() { await file('MemberTest.java'); await wait(0.6); await find('already has 3 tools'); await wait(2.5); },
  },
  'run-tests': {
    before: async () => { await key('Escape'); await key('alt+F12'); await wait(1); await command('cd system/lending'); await command('clear'); },
    async film({ fast }) { await wait(0.2); await command('mvn test -pl lending', fast); await wait(1.5); },
  },
};
/** Ctrl+F on the open file: the place, in the middle of the screen. */
async function find(words) { await key('ctrl+f'); await wait(0.5); await type(words, 30); await wait(0.8); }
