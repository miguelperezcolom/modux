/** What Maven is asked to do. The model names versions and environments: they reach a shell, so they are looked at. */
import * as fs from 'node:fs';
import * as path from 'node:path';
import type { Environment } from './session.ts';

export const FINDINGS = 'target/modux-findings.json';

export interface Command { dir: string; command: string; args: string[] }

const word = (text: string) => {
  if (!/^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(text)) throw new Error(`'${text}' is not a valid name`);
  return text;
};

function maven(dir: string, ...args: string[]): Command {
  const windows = process.platform === 'win32', wrapper = path.join(dir, windows ? 'mvnw.cmd' : 'mvnw');
  return { dir, command: fs.existsSync(wrapper) ? wrapper : 'mvn', args: ['-B', ...args] };
}

export type Level = 'LOCAL' | 'COORDINATED' | 'CRITICAL';

export function level(value: unknown): Level {
  if (value === 'LOCAL' || value === 'COORDINATED' || value === 'CRITICAL') return value;
  throw new Error('Unknown Evolve risk level');
}

/** A file opened in a trusted window may belong to another project, even through a link. */
export function canEvolve(catalog: string, trustedRoot?: string): boolean {
  if (!trustedRoot) return false;
  try {
    const dir = path.dirname(catalog), root = fs.realpathSync(trustedRoot);
    const inside = (file: string) => {
      const relative = path.relative(root, fs.realpathSync(file));
      return !path.isAbsolute(relative) && relative !== '..' && !relative.startsWith('..' + path.sep);
    };
    const pom = path.join(dir, 'pom.xml'), wrapper = path.join(dir, process.platform === 'win32' ? 'mvnw.cmd' : 'mvnw');
    return inside(dir) && inside(catalog) && fs.statSync(catalog).isDirectory() && inside(pom) && fs.statSync(pom).isFile()
      && (!fs.existsSync(wrapper) || inside(wrapper) && fs.statSync(wrapper).isFile());
  } catch { return false; }
}

export function unsaved(dir: string, dirtyFiles: string[]): boolean {
  return dirtyFiles.some(file => {
    const relative = path.relative(dir, file);
    return !path.isAbsolute(relative) && relative !== '..' && !relative.startsWith('..' + path.sep);
  });
}

export function evolve(catalog: string, risk: Level): Command {
  const name = path.basename(catalog);
  if (name !== 'modux' && name !== '.modux') throw new Error('Expected a Modux model');
  return maven(path.dirname(catalog), '-N', 'modux:evolve', `-Dmodux.evolve.level=${level(risk)}`, `-Dmodux.modelPath=${name}`);
}

export const check = (dir: string) => maven(dir, 'modux:validate', '-Dmodux.validateOnly=true', `-Dmodux.report=${path.join(dir, FINDINGS)}`);

export const changes = (dir: string, release?: string) =>
  maven(dir, 'modux:generate', 'modux:changes', '-Dmodux.changes.fail=false', ...(release ? [`-Dmodux.changes.release=${word(release)}`] : []));

/** One Maven run, so a model that does not validate never gets deployed. */
export const deploy = (dir: string, { name }: Environment) => maven(dir, 'modux:validate', 'modux:generate', 'modux:deploy', `-Dmodux.env=${word(name)}`);

/** `stop`, not `down`: the next run finds its data. */
export const stop = (output: string): Command => ({ dir: output, command: 'docker', args: ['compose', '-f', 'docker-compose.yml', 'stop'] });
