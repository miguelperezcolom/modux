/** The extension, and the editor it hosts: the bundle `editor/` built, not a copy kept here. */
import { build } from 'esbuild';
import { copyFileSync, existsSync, mkdirSync, readdirSync, rmSync } from 'node:fs';

const editor = '../editor/dist';
if (!existsSync(`${editor}/modux-editor.js`)) throw new Error('Build the editor first: npm run build in editor/');
rmSync('dist', { recursive: true, force: true });
mkdirSync('dist/editor', { recursive: true });
for (const file of readdirSync(editor).filter((name) => name.endsWith('.js'))) copyFileSync(`${editor}/${file}`, `dist/editor/${file}`);
copyFileSync('../LICENSE', 'LICENSE');
await build({ entryPoints: ['src/extension.ts'], outfile: 'dist/extension.js', bundle: true, platform: 'node', format: 'cjs', target: 'node20', external: ['vscode'] });
